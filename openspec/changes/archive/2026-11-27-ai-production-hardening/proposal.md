## Why

全项目功能检测（API 冒烟 32/32、浏览器 E2E 11 页、生产构建、mvn test）确认 AI 功能链路可用，但对照企业生产环境仍有 6 项短板：①每个 AI 对话裸起平台线程且无全局并发上限，高并发下线程数无界；②LLM/Embedding 全局唯一激活配置，上游单点、无自动切换与重试；③Embedding 查询无缓存，同问题重复调用上游；④SSE 响应未带反代兼容头，经 nginx 部署会被缓冲导致「卡住后一次性吐完」；⑤API Key 明文入库，企业安全审计不可接受；⑥缺参异常落到 500 兜底而非 400（冒烟中 `/system/dict/data/list` 无 `dictType` 实测复现）。

## What Changes

- **并发治理**：开启 Spring Boot 虚拟线程（`spring.threads.virtual.enabled=true`），AI 对话/计划 SSE 工作线程改虚拟线程；新增全局 AI 并发上限（信号量，yml 可配，默认 20），超限时 SSE 立即返回可读「繁忙」提示而非无限排队
- **上游主备自动切换**：LLM 与 Embedding 的激活语义从「全局唯一激活」扩展为「主配置（is_active=1）+ 已启用备选（enabled=1）」；主配置请求失败时自动切换下一个备选重试一次，全部失败才抛 AiUpstreamException；管理页列表展示主/备标记
- **Embedding 查询缓存**：检索与 AI 工具的查询向量缓存至 Redis（`vben:emb:cache:{model}:{sha256}`，TTL 7 天），命中跳过上游调用；仅缓存查询向量，文档块向量不变
- **SSE 反代兼容**：AI SSE 响应头追加 `X-Accel-Buffering: no` 与 `Cache-Control: no-cache`，规避 nginx 缓冲；README 注意事项补充网关空闲超时需大于 SSE_TIMEOUT
- **API Key 加密存储**：sys_llm_config / sys_embedding_config 的 api_key 列改为 AES-GCM 应用级加密（密钥走环境变量，不进 git），存量明文启动时自动迁移（`enc:` 前缀标记）；接口回显脱敏、编辑留空不修改语义不变；Embedding/LLM 连通测试与运行时解密透明
- **错误语义修复**：GlobalExceptionHandler 补 `MissingServletRequestParameterException` → 400（中英消息 key）；README 同步生产化注意事项

## Capabilities

### Added Capabilities

- `ai/runtime-reliability`: AI 运行时可靠性——虚拟线程承载 SSE 工作线程、全局并发上限与繁忙拒绝、Embedding 查询向量 Redis 缓存、SSE 反代兼容响应头

### Modified Capabilities

- `system/llm-config`: 模型配置管理 MODIFIED——新增主/备语义（激活为主、其余启用为备）、主失败自动切换备选；api_key 加密存储
- `system/embedding-config`: Embedding 配置管理 MODIFIED——同上主备切换与 api_key 加密
- `ai/assistant`: AI 对话 MODIFIED——并发超限返回可读繁忙提示；上游失败按主备链自动切换后才报错
- `ai/knowledge-base`: 混合检索 MODIFIED——Embedding 查询向量走 Redis 缓存（命中不调上游）
- `system/error-semantics`（新建）: 全局 HTTP 错误语义——缺参 400、404/401/403/409/429/502 映射完整化

## Impact

- 后端：`application.yml`（虚拟线程 + 并发上限配置）、`module/ai/controller/AiController.java`（虚拟线程 + 并发闸门 + SSE 头）、`module/ai/llm/`、`module/ai/emb/`（ActiveXxxResolver 主备链 + Key 解密 + 消息 key）、新增 `common/CryptoService` 或 module 内加密组件、`common/GlobalExceptionHandler.java`、`messages(.properties|_en_US.properties)`、`bootstrap/`（存量 Key 迁移 Runner）、README
- 前端：`views/system/llm/index.vue`、`views/system/embedding/index.vue`（主/备标记列）、语言包（中英）
- 数据库：api_key 列内容迁移（启动自动，无 schema 变更）
- 验证：`mvn -q compile` + `mvn test`、`pnpm check:type`、连通测试与对话 E2E 走查、Redis 缓存命中验证
