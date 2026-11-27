## Context

全项目检测（API 冒烟 32/32、E2E 11 页、AI 对话真实成功）确认功能链路健康，生产化短板集中在 6 点。关键代码事实：

- AiController.chat/plan：`new Thread(...)` 平台线程，`@RateLimit` 仅限发起频率（10/6 次每分每用户），无并发闸门
- ActiveEmbeddingResolver/ActiveLlmResolver（模块内激活解析器）：仅取 `is_active=1 AND enabled=1` 单条；embedding spec 现有「MUST NOT 静默降级到其他配置」句需随主备链修改
- GlobalExceptionHandler：仅 NoResourceFoundException→404、HttpMessageNotReadableException→400、AiUpstreamException→502；MissingServletRequestParameterException 落 500 兜底（冒烟实测）
- api_key 列明文存储（AGENTS 已知取舍），接口回显已有脱敏与「编辑留空不修改」语义
- Redis 已可用（key 统一 `vben:` 前缀，RedisKeys 集中管理）；Spring Boot 3.5 支持虚拟线程开关

## Goals / Non-Goals

**Goals:**
- AI 并发有界：虚拟线程 + 全局并发上限 + 繁忙快速拒绝
- 上游可用性：LLM/Embedding 主备自动切换（每请求一次降级机会）
- Embedding 查询向量 Redis 缓存（换模型自动隔离）
- SSE 反代兼容响应头
- API Key 静态加密（AES-GCM + 存量自动迁移）
- 缺参 400 语义修复

**Non-Goals:**
- 不做多实例负载均衡/分布式并发协调（单实例信号量够当前规模，多实例部署超出本次范围）
- 不做请求级自动重试 N 次/指数退避（仅一次主备切换，避免放大上游故障）
- 不改 IM/WebSocket、文件上传、认证链路
- 不做配置表结构变更（主备语义复用现有 is_active/enabled 字段）

## Decisions

### D1：虚拟线程全局开启 + AI 任务改虚拟线程

`application.yml` 加 `spring.threads.virtual.enabled=true`（Tomcat 请求线程一并虚拟化）；AiController 的 `new Thread(...)` 改 `Thread.ofVirtual().name("ai-chat-", 0).start()`（语义不变，仍 daemon 等价——虚拟线程天然 daemon）。并发闸门：AiController 内静态 `Semaphore`，容量读 yml `vben.ai.max-concurrent`（默认 20），`tryAcquire` 失败发 SSE error 事件「AI 服务繁忙」并立即完成；finally 释放（onCompletion/onTimeout/onError 与正常结束都覆盖——CancelToken 已有钩子，释放挂在 try/finally）。备选否决方案：专用有界线程池（引入队列等待语义，体验差且配置复杂）。

### D2：主备链 = is_active 主 + enabled 备，每请求一次降级

ActiveXxxResolver 扩展为返回有序配置列表（主在前，备按 create_time/id 序）；EmbeddingClient/LlmClient 调用处包一层 fallback：仅当错误为连接类/认证类/上游 5xx（AiUpstreamException）时切下一个，业务错误不切。每次调用最多尝试 主+全部备 各一次，全部失败抛原 AiUpstreamException。管理页列表新增「主/备」展示列（前端 tag：使用中=主，enabled=1 且非激活=备）。spec 冲突处理：embedding「全局唯一激活」需求正文随主备链改写（删除「MUST NOT 降级到其他配置」句）——该句是单配置时代的防呆，与显式配置的备选链语义不同。

### D3：Embedding 查询缓存按模型绑定

Redis key：`vben:emb:cache:{model}:{sha256hex(text)}`，TTL 7 天，value 为向量 JSON。KbSearchService.search 与 search_knowledge 工具共用的查询向量化入口处实现（单点，两条链路同时受益）；文档块入库向量化不缓存（一次性写入）。维度一致性校验在缓存读取后照常执行（模型与库维度错配仍报错）。缓存淘汰不主动做（TTL 足够，key 空间随模型切换自然隔离）。

### D4：SSE 头 + 文档

AiController SSE 响应（chat/plan 三处）追加 `X-Accel-Buffering: no`、`Cache-Control: no-cache`；README 注意事项补「网关空闲超时 > SSE_TIMEOUT_MS（当前 5 分钟）」。

### D5：API Key AES-GCM 加密

新增 `module/ai/common/AiKeyCipher`（或 common 下 CryptoService）：AES-GCM，密钥来自 yml `vben.security.data-key`（环境变量 `VBEN_DATA_KEY` 注入，Base64 32 字节，缺省时启动 fail-fast 提示配置——符合 Redis fail-fast 惯例）；密文格式 `enc:base64(iv||ciphertext)`。写路径：新增/编辑保存时加密；读路径：调用上游时解密（脱敏逻辑基于解密后原文或直接基于密文长度——统一为解密后脱敏，回显链路不变）。存量迁移：ApplicationRunner 启动时扫描两表，非 `enc:` 前缀且非空值加密回写（幂等，逐行事务）。连通测试走同一解密链路，无感。

### D6：缺参 400

GlobalExceptionHandler 新增 `MissingServletRequestParameterException` handler → 400 + `error.param.missing`（`{0}`=参数名，中英同步）；校验该 handler 不吞已有机型。

## Risks / Trade-offs

- [虚拟线程下 synchronized 阻塞 pin 问题] → 项目无长持锁 synchronized（HikariCP/MyBatis 3.5+ 兼容虚拟线程）；检测手段：mvn test + E2E 对话冒烟
- [主备切换掩盖主配置故障感知] → 切换时 log.warn 打印「主配置 X 失败已切换备选 C」，管理页主/备标记可见，便于运维发现
- [缓存向量与上游模型版本漂移] → key 绑定模型名；同模型上游静默换版本的场景接受（Embedding 模型版本变更本就要求重建库）
- [存量迁移密钥丢失导致 Key 不可解] → 密钥仅环境变量注入，README 注意事项写明备份要求；迁移前日志提示受影响行数
- [并发上限对单实例语义] → 多实例部署时上限按实例数放大，README 注明

## Migration Plan

1. 代码合入后新环境直接生效（新库 Key 写入即密文）
2. 存量环境：设置 `VBEN_DATA_KEY` 环境变量 → 重启，启动 Runner 自动加密存量明文 Key（幂等可重跑）
3. 回滚：代码回退即回明文写入；密文数据重新明文需手动（Key 数据可重建，接受）

## Open Questions

- VBEN_DATA_KEY 缺省时 fail-fast 还是生成临时密钥并告警？→ 采取 fail-fast（与 Redis fail-fast 惯例一致），任务 5.x 里落地
