## 1. 并发治理与 SSE 反代（ai/runtime-reliability）

- [x] 1.1 `application.yml` 开启 `spring.threads.virtual.enabled=true` 并新增 `vben.ai.max-concurrent`（默认 20）配置项与注释
- [x] 1.2 `AiController`：chat/plan 三处 SSE 工作线程改 `Thread.ofVirtual()`；新增全局 `Semaphore` 并发闸门（tryAcquire 失败发 SSE error「繁忙」并立即完成；finally 释放，覆盖停止/超时/断连）
- [x] 1.3 AiController 三处 SSE 响应追加 `X-Accel-Buffering: no` 与 `Cache-Control: no-cache` 响应头
- [x] 1.4 新增并发闸门与繁忙提示相关消息 key（`error.ai.busy`，中英同步）
- [x] 1.5 验证：并发模拟（连续发起对话至超限）触发繁忙提示、正常对话不受影响

## 2. 上游主备自动切换（llm/embedding）

- [x] 2.1 `ActiveLlmResolver`/`ActiveEmbeddingResolver` 扩展为有序配置链（主=激活，备=其余 enabled=1 按 create_time/id 序）
- [x] 2.2 LLM/Embedding 调用层包 fallback：仅连接失败/认证失败/上游 5xx 时切下一个备选各重试一次，全部失败抛原 AiUpstreamException；切换时 log.warn 记录主备切换
- [x] 2.3 前端 `views/system/{llm,embedding}/index.vue` 列表新增「主/备」标记列（使用中=主 tag，enabled=1 非激活=备 tag），语言包中英同步
- [x] 2.4 验证：主配置地址改错后检索/对话自动走备选（log 出现切换记录、用户无感知），恢复主配置后回归主

## 3. Embedding 查询缓存（ai/runtime-reliability）

- [x] 3.1 查询向量化入口接入 Redis 缓存：key `vben:emb:cache:{model}:{sha256(text)}`、TTL 7 天、RedisKeys 统一登记；命中跳过上游，未命中回写；仅查询向量，块向量不缓存；缓存读后维度一致性校验照常
- [x] 3.2 验证：同一查询第二次检索上游零调用（Redis key 存在）、切换模型后缓存隔离

## 4. API Key 加密存储（llm/embedding 共用）

- [x] 4.1 新增 AES-GCM 加解密组件（`enc:base64(iv||ciphertext)` 格式，密钥 yml `vben.security.data-key` ← 环境变量 VBEN_DATA_KEY，缺省启动 fail-fast 提示）
- [x] 4.2 写路径接入：llm/embedding 新增/编辑保存时加密为密文；读路径：上游调用与连通测试解密透明，回显脱敏链路不变
- [x] 4.3 存量迁移：ApplicationRunner 启动扫描两表，非 `enc:` 且非空值逐行加密回写（幂等），启动日志提示迁移行数
- [x] 4.4 验证：库中 api_key 全为 `enc:` 密文；连通测试与对话正常；未设环境变量时启动报可读错误

## 5. 错误语义修复（system/error-semantics）

- [x] 5.1 GlobalExceptionHandler 新增 `MissingServletRequestParameterException` → 400 + `error.param.missing`（{0}=参数名，中英同步）
- [x] 5.2 验证：`/system/dict/data/list` 无参返回 400 可读错误（不再 500），JSON 语法错误仍 400

## 6. 文档与验证归档

- [x] 6.1 README 同步：虚拟线程/并发上限/主备切换/Key 加密（VBEN_DATA_KEY 备份要求）/SSE 网关超时注意事项；AI 平台功能描述更新主备语义
- [x] 6.2 `mvn -q compile` + `mvn test` 全绿；`front/` 下 `pnpm check:type` 通过
- [x] 6.3 E2E 走查：模型配置/Embedding 页主备标记、AI 对话正常流式、检索测试正常（需先修复 Embedding 上游地址）、Redis 缓存 key 存在
- [x] 6.4 归档 openspec 变更（`openspec validate ai-production-hardening --strict` 通过 → `openspec archive ai-production-hardening --yes`，sync delta → archive）
