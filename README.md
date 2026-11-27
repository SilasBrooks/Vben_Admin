# Vben Admin 管理系统

> 企业级中后台管理系统：**Spring Boot 3 (JDK 21) + MyBatis-Plus + PostgreSQL** 后端，**Vue 3 + Vite + Element Plus（Vben Admin 5.7）** 前端，内置**按钮级 RBAC 权限体系**与 **AI 智能助手（可插拔 LLM Agent 编排）**。
>
> 前后端完全分离、服务端无状态（JWT 双 Token），开箱即可对接 Vben Admin 前端，也可作为新项目的权限底座二次开发。

---

## 项目亮点

- **按钮级 RBAC + 动态路由**：菜单驱动前端路由生成，接口层自定义拦截器按权限码（如 `System:User:Add`）校验，前端按钮用 `v-access:code` 指令同步显隐，前后端权限一码贯通
- **JWT 双 Token + token 版本号即时失效**：accessToken 走响应体、refreshToken 走 httpOnly Cookie；改密/重置密码/禁用用户/强制下线通过 Redis 中的版本号让已签发 token 立即作废，兼顾无状态水平扩展与"服务端可控失效"
- **安全邮箱找回密码**：已绑定时默认收起表单，点击「更换安全邮箱」后再填写；同屏填写邮箱、当前密码和验证码，验证码框右侧发送、独立按钮绑定；找回时校验图形验证码及已绑定邮箱验证码，Redis 原子防重放，重置后旧登录凭证失效，可复用现有邮箱 SMTP
- **数据权限（行级）**：`@DataScope` 注解 + AOP 切面 + ThreadLocal 上下文，按部门/角色动态改写 SQL 过滤范围，支持"仅本人/本部门/本部门及以下/自定义"多种粒度
- **AI 智能助手**：DeepSeek 流式 SSE + 工具调用（Function Call）Agent 编排——查询类工具自动执行回喂，写操作类工具生成确认卡片、用户确认后才落库；服务端按权限码双重校验；会话支持按轮截断 + 滚动摘要 + 本地持久化；回复以 Markdown 渲染（XSS 双重防线），代码块带语言标签 / 一键复制 / 长代码折叠，流式输出尊重用户滚动位置；**生产化运行时**——SSE 工作任务跑在虚拟线程上、全局 AI 并发上限（超限立即返回可读「繁忙」提示）、LLM/Embedding 主备自动切换（主配置连接/认证/5xx 失败按创建顺序切备选各重试一次）、Embedding 查询向量 Redis 缓存（换模型自动隔离）、SSE 响应携带反代兼容头
- **知识库 RAG（pgvector 向量检索）**：md/txt/pdf/docx 文档上传后异步切块（Markdown 标题感知 + 重叠滑动窗口）→ Embedding 向量化落库，支持**大文件分片上传**（200MB 上限：分片前纯前端增量计算 SHA-256 → init 幂等领号 / **秒传**（同内容文件零上传直入库）/ 并发 3 路分片单片重试 / complete 服务端哈希完整性校验；失败保留会话断点续传）；PDF（PDFBox 按页）与 Word（POI 按段落）服务端文本解析，扫描件/损坏文件给出可读失败原因；管道按阶段持久化进度（解析→切块→向量化，逐批落 processed_chunks 断点），失败可从断点重试、服务重启自动恢复标注，处理中文档的半成品块不可被检索污染；AI 对话自动检索知识库并引用出处（文件名 + 命中片段 + 相似度），溯源卡片可一键**「查看原文」**——按块预览文档正文并滚动定位高亮引用块；独立检索测试弹窗可视调参 topK，检索为 pgvector 与 PG 全文双通道 RRF 融合排序；Embedding 模型与对话模型同款可插拔管理（标准 OpenAI 协议 + 火山方舟多模态 vision 双协议风格、连通测试回传维度、全局唯一激活）
- **Claude 式 Agent Skills**：SKILL.md 能力包（name/描述/正文 ≤ 8000 字符）支持在线维护与 **zip 目录包上传**（对齐 Claude 官方格式 `skill-name/SKILL.md + references/`，上传即解析 frontmatter 建技能、原包归档可下载），对话注入轻量技能清单（渐进式披露），AI 按需调用 `activate_skill` 加载正文、`load_skill_file` 读取包内参考文件（三级披露）——新增技能零代码、即时生效；内置 3 个示例技能（公告撰写 / 会话排障 / 会议纪要）
- **声明式操作审计**：`@OperLog` 注解 + 切面自动记录操作人/入参/结果/耗时/IP，密码字段自动脱敏，异步落库不影响主流程
- **鉴权快照缓存 + 静态资源预压缩**：JWT 认证的权限快照（角色 + 权限码）缓存于 Redis（5 分钟 TTL 兜底），命中时每请求省去 3 条装配 SQL，用户/角色/菜单三级变更即时精准失效、Redis 异常自动降级回源（语义与无缓存一致）；前端构建产出 .gz/.br 预压缩产物，nginx `gzip_static` 直接发送、免实时压缩 CPU 开销
- **工程化变更管理**：使用 [OpenSpec](openspec/changes/archive/) 规范驱动开发，每个功能有 proposal / design / spec / tasks 四件套并归档可追溯

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 21、Spring Boot 3.5.6、MyBatis-Plus 3.5.12、JJWT 0.12.6、spring-security-crypto（BCrypt） |
| 数据库 | PostgreSQL 18（开发，Docker）、MySQL（生产就绪，`schema-mysql.sql`） |
| 缓存/会话 | Redis 7+（Docker）：验证码、登录锁定、限流窗口、token 版本号、在线会话、鉴权权限快照、WebSocket 推送跨实例广播（集中式状态，重启不丢、多实例共享） |
| 前端 | Vue 3、Vite、Element Plus、Pinia、Vue Router、Vben Admin 5.7 monorepo（pnpm + turbo） |
| AI | LLM 可插拔：模型配置页管理多厂商（OpenAI 兼容协议，SSE 流式 + Function Call），主/备语义（激活为主、其余启用为备，主失败自动切换）；yml `DEEPSEEK_API_KEY` 兜底；API Key AES-GCM 加密入库（密钥走环境变量） |

## 功能清单

| 模块 | 内容 |
|---|---|
| 认证 | 登录 / 双 Token 刷新 / 登出 / BCrypt 密码加密 / 凭证变更与强退后旧 token 即时失效（版本号机制）；返回登录自动清理未提交的密码与校验状态，保留记住账号功能；账号由管理员统一创建，不提供自助注册 |
| 登录安全 | 服务端图形验证码（一次性 + 2 分钟有效期）、失败锁定（用户名/IP 双维度 15 分钟 5 次）、声明式接口限流 `@RateLimit`——状态存 Redis，重启不丢、多实例共享 |
| 邮箱验证与找回 | 个人中心同屏发送验证码与独立按钮绑定安全邮箱（与联系邮箱隔离），已绑定时点击「更换安全邮箱」展开表单 / 账号 + 图形验证码发信 / 6 位邮箱验证码重置密码 / 5 分钟有效、5 次尝试、60 秒发送冷却；登录页仅保留账号密码、记住账号与忘记密码 |
| 防重复提交 | `@Idempotent` 注解 + Redis SETNX 原子占位：同用户在时间窗内重复提交返回 409（未登录降级 IP 维度），资料修改、文件上传等写接口已接入 |
| 系统管理 | 用户、角色、菜单、部门管理（CRUD + 树形结构 + 分页） |
| 权限 | 按钮级 RBAC 权限码、菜单驱动动态路由、角色授权；刷新或新窗口直达后台页面时先初始化菜单，个人中心与消息中心同样适用；菜单分组可同时展开，互不自动收起 |
| 数据权限 | 部门粒度行级数据隔离（stockAdmin 角色为演示账号） |
| 监控 | 操作日志、登录日志（声明式采集）、在线用户（活跃会话列表：30 分钟滑动窗口，每次请求自动续期——登出/强制下线/改密/长时间无操作即从列表消失，ver 失配残留自愈；强制下线即时踢出且禁止对自己执行） |
| 数据字典 | 可维护字典 + 前端 `useDict` hook（自动缓存共享） |
| 文件存储 | 可插拔存储抽象（`StorageService`）：本地磁盘 / MinIO 对象存储（`vben.file.storage=minio` 切换，启动自动建桶，对象存储解决多实例文件不共享与单机丢失）、扩展名白名单 + 10MB 上限 + UUID 随机存储名、文件管理页（列表/上传/预览/删除）、头像上传接入 |
| 仪表盘 | 工作台/分析页双页分工（`GET /dashboard/summary` 登录即可，监控类数据块按权限过滤下发）：**工作台=今日视角+操作入口**——6 张今日概况卡（今日登录成功/失败、今日操作、当前在线、今日 AI 调用/Token，点击跳对应页面——按目标页权限码守卫，无权限不响应跳转）+ 快捷入口（按权限码显隐）+ 登录趋势折线图 + 最近登录；**分析页=全局洞察**——6 张累计概览卡（含**累计 AI 调用/AI Token**）+ AI Token 用量趋势（token 柱 + 调用次数线双轴，全站唯一 AI 趋势图）+ 部门/模型/模块三张分布图（Top5，无 AI 记录展示空态）+ 最近操作，替代模板演示数据；**权限过滤**——登录/操作日志类数据块（登录趋势/最近登录/模块分布/最近操作及对应累计与今日计数）仅对持有 `Monitor:LoginLog:List` / `Monitor:OperLog:List` 权限码的用户下发，无权限装配 null 前端整块隐藏（null=不可见区别于 0=没发生，其余统计全员可见） |
| 个人中心 | 头像上传（登录即可，同步 header）、昵称/个人简介编辑（`PATCH /user/profile` 登录即可，仅限本人）、修改密码（成功后强制重新登录，旧 token 即时失效） |
| 站内通知 | 顶栏铃铛统一聚合三类消息（微信式交互）：**聊天消息**（IM 未读会话，点击直达 `/im?peer=` 定位会话）+ **公告/通知**（`sys_notice`，公告跳消息中心公告筛选、通知点击已读），红点 = IM 未读 + 通知未读，hover 浮层预览、铃铛本体不跳转；安全事件（强退/密码重置/停用/授权变更）自动通知当事人；页面操作后经 `notice:refresh` 事件同步铃铛（`/api/notice/*` 登录即可、支持 msgType 过滤；`/api/ws/notice`、`/api/ws/im` 双通道实时推送，handler 按 userId 多连接推送互不顶替） |
| 公告广播 | 管理员发布页（系统管理 → 公告发布，super/admin 可见）：按全员/部门（部门树多选）/指定用户（搜索多选）三粒度发布，复用站内通知通道落库 + 铃铛实时推送（`msg_type=announcement`，`POST /notice/announce` 挂 `Notice:Announce:Publish` 权限码 + 幂等防重，仅发送启用账号）；公告记录发布人登录名快照（`sys_notice.publisher`），消息中心公告列表展示发布人 |
| 消息聊天（IM 单聊） | 用户间一对一私聊（`sys_message` 落库可回溯，离线重登可见）：联系人选择、会话列表（未读数）、历史消息（游标分页）、发送与已读回执（`/api/im/*` 登录即可，仅操作本人会话，发送按用户限流 60 次/分钟）；`/api/ws/im?token=` 实时推送，对方在线即时送达并回已读回执；独立「消息聊天」页全员可见；微信式消息右键菜单（引用 / 复制 / 删除）：引用发送时固化内容快照（`quote_id` + `quote_content`，校验被引用消息须属当前会话，原消息删除后引用仍可显示）、相对时间展示（刚刚 / N 分钟前 / N 小时前 / 昨天 / 前天 / 其他具体时间）；单侧删除——`sender_deleted` / `receiver_deleted` 双标记列，删除消息或删除会话仅本人视角不可见（会话汇总、未读统计同步过滤），对方不受影响 |
| 国际化 | 前端中英双语（`zh-CN` / `en-US`）：认证、系统管理、监控、文件、仪表盘、个人中心、AI 助手全量文案走 vue-i18n 语言包（`apps/web-ele/src/locales/langs/`），头部一键切换、刷新持久；侧边栏菜单标题（数据库存 i18n key）随语言同步切换；后端错误消息同步双语——前端每请求携带 `Accept-Language`，后端 BizException/校验注解/幂等限流/401 均按请求语言返回（`messages.properties` 中文兜底 + `messages_en_US.properties`，约 120 条消息 key） |
| API 文档 | springdoc 自动生成 OpenAPI 3 + Swagger UI（`/api/swagger-ui/index.html`，dev 开启 / prod 关闭） |
| AI 助手 | 真 Agent（plan-and-execute）：**27 个内置工具注解自动注册**（Service 方法标 `@AiAgentTool` 即成为 AI 工具，零 switch 适配），工具按登录用户权限码**动态可见可调**；AI 自主多步规划——多写操作任务先产出执行计划（目标+步骤+理由），前端计划卡确认后 SSE 步骤流顺序执行（等待/执行中/成功/失败实时反馈）；高危操作（删除用户/角色/部门、重置密码、强退、菜单授权）计划卡单独标红 + 执行前**二次确认弹框**，服务端 Redis 暂存 10 分钟；任一步失败即终止、每步执行前再校验权限；单写操作仍走轻量确认卡；知识库命中回答自动附**引用溯源卡片**（文档名/块序/融合分，点击展开原文摘要，带 docId 时可「查看原文」——弹窗按块预览并滚动定位高亮引用块；存量消息无 docId 自动隐藏入口） |
| 模型配置 | AI 底层模型可插拔（AI 平台 → 模型配置）：自定义添加任意 OpenAI 兼容协议模型（DeepSeek / Qwen / Kimi / GLM / Ollama / one-api 等），可配接口地址、API Key（AES-GCM 加密入库、接口回显脱敏、编辑留空不修改）、模型名、温度 / 最大 token / 超时；一键连通测试（非流式 ping 返回耗时与回显）；**主/备语义**——激活配置为主配置、其余已启用配置按创建顺序自动成为备选链（列表主/备标记），主配置连接/认证/5xx 失败时自动切换下一备选各重试一次，切换无感知并记录日志，即时生效无需重启；未配置激活模型时回退 yml `DEEPSEEK_API_KEY` 兜底（备选链全部失败不回退兜底，返回可读错误）；**LLM 流式调用自动采集用量**——请求携带 `stream_options.include_usage`，响应尾帧 usage 分片（choices 为空数组）触发回调落库 `sys_llm_call_log`（scene=chat/summarize、model、prompt/completion/total tokens、单请求耗时），无 usage 分片时 token 记空仅计调用次数，落库失败仅 log.warn 不影响对话 |
| 知识库 | RAG 混合检索问答（AI 平台 → 知识库）：md/txt/pdf/docx 上传，≤10MB 单请求、>10MB 自动分片（200MB 上限，SHA-256 秒传/断点续传/完整性校验）；异步管线切块（Markdown 标题归组 + 段落聚合 + 硬切重叠）→ Embedding 向量化 → 阶段进度可观测（处理中/完成/失败含原因，断点重试）；**混合检索**——pgvector 余弦与 PG 全文检索（应用侧中文滑动 bigram 分词 + tsvector GIN 索引，零扩展依赖）双通道 RRF 融合排序，检索测试弹窗标注命中通道与融合分；独立「检索测试」弹窗按 query + topK（1-10）预览命中；上传走幂等防重 + 权限码 `Kb:Doc:*` |
| Embedding 配置 | 向量模型可插拔（AI 平台 → Embedding 配置）：任意 OpenAI 兼容 `/v1/embeddings` 接口，协议风格可选「标准 OpenAI」或「方舟多模态」（火山方舟 doubao-embedding-vision 系列走 `/embeddings/multimodal`），连通测试自动回填向量维度；**主/备语义与 Key 加密**同模型配置——主配置向量化失败自动切换备选；**查询向量 Redis 缓存**——检索与 AI 工具的查询向量按模型绑定缓存 7 天（命中跳过上游调用，换模型/主备切换自动隔离），文档块向量不入缓存；切换不同维度的模型后需重建知识库向量（见注意事项） |
| AI 技能 | Claude 式 Agent Skills（AI 平台 → AI 技能）：SKILL.md 能力包在线维护（name 小写字母数字连字符、描述 ≤ 300、正文 ≤ 8000）+ zip 技能包上传（对齐 Claude 官方目录格式：`SKILL.md` frontmatter 自动解析建技能，references/assets 随包归档；zip 安全三道闸——路径穿越拒绝、条目 ≤ 200 / 解压总量 ≤ 20MB、SKILL.md 唯一定位），带包技能可浏览与下载包内文件/原包；启用技能（上限 20 个）注入对话系统提示——AI 先看清单再按需 `activate_skill` 加载全文、`load_skill_file` 读取包内参考文件（三级渐进式披露）；内置技能只读保护，新增/修改即时生效无需重启 |
| 一键部署 | Docker Compose 编排（PG + Redis + 后端 + 前端 nginx 同源反代）：本地构建或 GHCR 免构建拉取均可，docker profile 自动建库、安全开关默认关闭，后端镜像分层 + JVM 容器内存约束 |
| CI | GitHub Actions 双流水线：后端 `mvn test`（幂等切面/IP 工具等单测）+ 前端 `pnpm build`，push/PR 自动执行；push 到 gy/master 且测试全绿后自动构建双镜像发布 GHCR |

## 快速开始

### 方式一：Docker 一键部署（推荐演示）

**方式 A：免构建拉取（分钟级，需 CI 镜像已发布）**

CI 在 push 到 gy / master 且测试全绿后自动构建双镜像发布到 GHCR，部署机无需任何构建环境：

```bash
docker compose pull backend frontend
docker compose up -d
```

首次拉取前需把两个 GitHub Package 改为公开：仓库页 Packages → 对应包 → Package settings → Change visibility → Public（仓库本身 public，无额外泄露面）；公开后拉取无需登录。镜像同时带 `latest` 与 `sha-<短哈希>` 标签，回滚时以对应 `sha-` 标签重启容器即可。

**方式 B：本地构建（不依赖 GHCR，首次 20 分钟级）**

```bash
docker compose up -d --build
```

访问 http://localhost:5888 ，账号见下表。说明：

- 编排四服务：PostgreSQL + Redis + 后端（Spring Boot，docker profile）+ 前端（nginx 托管产物并 `/api` 同源反代），方式 B 首次构建需拉取基础镜像并全量构建，耗时较长
- 与本地开发完全隔离：前端 **5888**、后端直连 **18080**（调试用），PG/Redis 不映射宿主端口；数据存 named volume（`vben-deploy-*`），不影响开发容器 vben5 / vben-redis，`docker compose down -v` 可彻底清空
- 首次启动自动建表 + 种子数据；验证码回显、SQL 日志、API 文档均已关闭（与生产语义一致）
- AI 助手：优先登录后在「系统管理 → 模型配置」添加并激活模型（OpenAI 兼容协议）；也可宿主机 `setx DEEPSEEK_API_KEY "<你的Key>"` 后**重开终端**再执行 compose 命令作为兜底，两者均未配置时仅 AI 功能提示未配置
- 镜像构建走国内镜像源前缀 `docker.1ms.run`（构建参数 `BASE_IMAGE_PREFIX` / compose 变量 `DOCKER_IMAGE_PREFIX` 可覆盖，CI 传空走官方源）；基础镜像拉取或 pnpm 安装受限时参照文件内注释换源
- PG 密码支持环境变量覆盖：`POSTGRES_PASSWORD`（默认演示值 123456）；后端容器带 JVM 内存约束（堆上限为容器限额 75% + OOM 快速失败），compose 可用 `mem_limit` 精确控制
- 后端镜像为 layertools 分层结构：仅改业务代码时重建，依赖层命中缓存，只重建业务层
- 由方式 B 改为拉取模式后，本地旧镜像 `vben-deploy-backend/frontend:latest` 不再被引用，可 `docker rmi` 清理

### 方式二：本地开发

#### 环境要求

- JDK 21、Maven 3.9+（全局安装即可）
- Node.js 22.18+ / 24、pnpm 10+（以 `front/package.json` 的 engines 为准）
- Docker（运行 PostgreSQL 与 Redis）

#### 1. 启动数据库与 Redis

```bash
docker run -d --name vben5 -p 5444:5432 -e POSTGRESQL_PASSWORD=123456 -e POSTGRESQL_DATABASE=vben5 bitnami/postgresql:18
docker run -d --name vben-redis -p 6379:6379 -v vben-redis-data:/data redis:7-alpine --appendonly yes   # 国内拉不动可换镜像源，如 docker.1ms.run/library/redis:8.8.0
```

> 表结构与种子数据由后端启动时自动执行（`schema-postgres.sql` + `data.sql`，全部幂等可重复执行）。
> Redis 承载验证码/登录锁定/限流/token 版本号/在线会话，后端启动时连不上会直接失败。

#### 2. 启动后端（端口 8080）

> **数据加密密钥零配置**：AI 的 API Key 以 AES-GCM 加密入库，密钥优先取环境变量 `VBEN_DATA_KEY`；未设置时首次启动自动生成到用户主目录 `~/.vben/data-key` 并复用（新 clone 开箱即跑，无需安装 openssl）。需要显式指定（跨机迁移/多环境隔离）时仍可手动生成：
> ```bash
> # 生成 32 字节随机密钥（Base64），并写入用户环境变量
> openssl rand -base64 32
> setx VBEN_DATA_KEY "<生成的值>"    # setx 后必须重开终端才生效
> ```
> docker 部署必须显式设置该环境变量（容器内不自动生成，未设置启动 fail-fast）；`~/.vben/data-key` 与环境变量密钥均务必安全备份，丢失后库中已加密 Key 需重新录入，详见 [docs/data-key-backup.md](docs/data-key-backup.md)。

```bash
mvn spring-boot:run -f service/pom.xml
```

#### 3. 启动前端（端口 5777）

```bash
cd front
pnpm install
cd apps/web-ele
pnpm dev
```

访问 http://localhost:5777 ，默认账号：

| 账号 | 密码 | 说明 |
|---|---|---|
| vben | 123456 | 超级管理员（全部权限） |
| stockAdmin | 123456 | 数据权限演示（仅库存部门数据） |

> AI 助手需要在「系统管理 → 模型配置」添加并激活模型；也可设置环境变量 `DEEPSEEK_API_KEY` 兜底（见注意事项）。

## AI 智能助手

登录后点击右下角悬浮按钮打开。能力与设计：

- **27 个工具、注解零适配注册**：业务 Service 方法标 `@AiAgentTool`（名称/标题/类型/权限码/是否高危）即自动成为 AI 工具，启动时反射扫描注册、JSON Schema 由方法签名生成——新增工具不再需要改任何注册代码。覆盖：用户/角色/部门/菜单/字典/文件/在线用户/登录日志/操作日志/仪表盘查询，用户/角色/部门/公告创建，用户/角色/部门删除，密码重置，在线强退，角色菜单授权，IM 聊天（联系人/会话/聊天记录查询、发消息——发送走确认卡片）
- **工具按权限动态下发**：每次对话按当前用户权限码过滤工具清单，无权限的工具模型根本"看不见"；执行接口独立二次校验（前端按钮不是安全边界）
- **plan-and-execute 真 Agent**：多写操作任务 AI 先产出执行计划（目标 + 步骤 + 理由），前端计划卡展示全貌，确认后 SSE 步骤流顺序执行并实时反馈每步状态；任一步失败立即终止；每步执行前再次校验权限
- **高危操作双保险**：删除用户/角色/部门、重置密码、强退、菜单授权标记 `danger=true`——计划卡单独标红，执行到该步时服务端暂停（Redis 暂存 10 分钟），用户二次确认后才继续
- **两档轻量路径**：单写操作仍走确认卡片；纯查询自动执行并把真实数据回喂模型
- **上下文记忆**：最近 50 条消息按完整轮次截断（不会切断工具调用配对），更早轮次由大模型滚动摘要为"此前对话摘要"注入；会话按用户隔离持久化在浏览器本地，刷新不丢
- **思考过程与平滑流式**：思考型模型（豆包 Seed / DeepSeek-R1 / GLM / Qwen thinking 等）的 `reasoning_content` 经 SSE `reasoning` 事件透传，前端可折叠思考面板实时流式展示（思考中流光 + 计时，正文开始后自动收起为「已深度思考（用时 Ns）」可回看）；正文与思考文本按积压自适应的打字机节奏逐字平滑揭示；发送消息立即滚动到底，上翻阅读不被拉回并出现「回到底部」悬浮按钮
- **数据安全**：查询结果字段裁剪（不含密码等敏感字段）；写操作复用既有业务层校验与自动填充
- **生产化运行时**：SSE 工作任务跑在虚拟线程上（`spring.threads.virtual.enabled=true`），全局并发上限 `vben.ai.max-concurrent`（默认 20）用信号量约束同时进行的对话/计划数，超限立即返回可读「繁忙」提示而非无限排队；LLM/Embedding 主备自动切换（仅连接/认证/上游 5xx 失败切备选各重试一次，流内失败不重试避免内容重复）；Embedding 查询向量 Redis 缓存（key 绑定实际模型，TTL 7 天）；SSE 响应携带 `X-Accel-Buffering: no` + `Cache-Control: no-cache` 反代兼容头

## 目录结构

```
├── front/                    # 前端（Vben Admin 5.7 monorepo）
│   └── apps/web-ele/         # 主应用：Vue3 + Element Plus（AI 助手在 src/components/ai-assistant/）
├── service/                  # 后端（Spring Boot 3.5）
│   └── src/main/java/com/vben/service/
│       ├── bootstrap/        # 启动与数据初始化（种子数据）
│       ├── common/           # 统一响应/异常/操作日志切面/storage 存储抽象（local 实现）
│       ├── config/           # Web/MyBatis-Plus 配置
│       ├── security/         # JWT 过滤器、权限拦截器、登录用户上下文
│       └── module/           # 业务模块：auth / user / system(角色部门) / menu / monitor / ai
│   └── src/main/resources/db/  # schema-postgres.sql / data.sql（幂等）
└── openspec/                 # 规范驱动开发：变更提案与归档
```

## 注意事项

- **账号管理**：后台不开放自助注册，登录页无创建账号入口；账号由管理员在「系统管理 → 用户管理」统一创建和分配权限。登录仍使用一次性图形验证码；登录失败后自动关闭验证码弹窗，再次登录会获取新验证码。

- **安全邮箱**：在「个人中心 → 安全邮箱」填写目标邮箱与当前密码，点击验证码输入框右侧的「发送邮箱验证码」，收到邮件后填写验证码并点击「绑定」。已绑定时默认隐藏表单，点击「更换安全邮箱」后再进行更换；绑定或更换成功后自动收起表单。发信请求单独等待最多 60 秒，发送成功后有 60 秒重发冷却；修改邮箱或密码后需重新获取验证码。基本设置中的联系邮箱不会自动成为安全邮箱。未绑定或无法收信时由管理员重置；找回的新密码要求 8–64 位 ASCII 可见字符，含字母和数字、无空格。
- **SMTP 配置**：本项目使用标准 SMTP，不内置按条计费的供应商。可复用支持 SMTP 的现有邮箱，免费额度与费用以邮箱服务商为准。后端进程需配置 `SMTP_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD`（邮箱服务商的 SMTP 授权码）和可选 `SMTP_FROM`（默认同用户名）。凭据只放部署环境或未跟踪的本地配置，不写入 Git。默认 587 + STARTTLS；使用 465 隐式 TLS 时设置 `SMTP_PORT=465`、`SMTP_SSL=true`、`SMTP_STARTTLS=false`。认证默认开启，只有无认证的本地测试邮件服务才设置 `SMTP_AUTH=false`。配置完成后重启后端；未配置时界面明确提示邮箱验证未开启，不伪造发信成功。
- **存量数据库升级**：安全邮箱存储于 `sys_user_recovery_email`，不迁移既有未验证邮箱。开发 PostgreSQL 启动时幂等建表；手工部署分别执行 `service/src/main/resources/db/upgrade-20260923-email-recovery-postgres.sql` 或 `upgrade-20260923-email-recovery-mysql.sql`。
- **知识库 / AI 技能（存量库升级）**：依赖 PostgreSQL **pgvector 扩展**（`CREATE EXTENSION IF NOT EXISTS vector`；本项目开发镜像 bitnami/postgresql:18 自带 vector 0.8.3，其他发行版需确认含扩展）。存量库手工执行 `service/src/main/resources/db/upgrade-20261009-kb-rag-postgres.sql`、`upgrade-20261009-agent-skills-postgres.sql`、`upgrade-20261010-emb-protocol-postgres.sql`、`upgrade-20261010-skill-packages-postgres.sql`、`upgrade-20261010-kb-large-file-postgres.sql`、`upgrade-20261012-kb-hybrid-fts-postgres.sql` 与 `upgrade-20261012-rerank-citation-postgres.sql`（幂等：建表 `sys_embedding_config` / `kb_doc` / `kb_chunk` / `agent_skill` / `kb_file` / `kb_upload_session` + 权限码 + 3 个内置技能 + `sys_embedding_config.protocol` 列 + `agent_skill` 技能包三列 + `kb_doc` 大文件管线五列 + `kb_chunk.content_tsv` 全文索引列与 GIN；其中精排部分由随后执行的 `upgrade-20261124-remove-rerank-module-postgres.sql` 撤销——删 `sys_rerank_config` 表与精排菜单/权限码/授权，AI 平台剩余 4 菜单重排）；**存量块的全文索引由应用启动时自动回填**（KbTsvBackfill，幂等可重跑），新库由启动 SQL 自动初始化。
- **菜单结构调整（存量库升级）**：手工执行 `service/src/main/resources/db/upgrade-20261119-remove-kb-eval-ai-catalog-postgres.sql`（幂等）：删除检索评测模块（`sys_kb_eval_*` 三表 + 菜单/权限码/授权），新建「AI 平台」一级目录并把模型配置 / Embedding / 知识库 / AI 技能 4 个菜单重挂至该目录（按 menu_name 强制定位与重排，管理员手工调整会被覆盖；随后由 `upgrade-20261124-remove-rerank-module-postgres.sql` 移除精排菜单并重排 4 菜单 order）；新库由 DatabaseSeeder 自动获得新结构。
- **AI 用量统计（存量库升级）**：手工执行 `service/src/main/resources/db/upgrade-20261013-llm-usage-postgres.sql`（幂等建表 `sys_llm_call_log` + create_time 索引，无菜单/权限码变更，开发库启动自动建表）；LLM 流式调用自动记录用量（scene/model/tokens/耗时），仪表盘工作台/分析页展示 AI Token 用量趋势与模型分布，`GET /dashboard/summary` 的 `aiUsage` 块登录即可读取。
- **Embedding 维度一致性**：向量列按激活模型维度写入，pgvector `vector` 列不固定维度（检索时校验查询向量与库内向量维度一致，不一致报错提示重建）。**切换不同维度的 Embedding 模型后需删除并重新上传知识库文档**，否则检索失败；建议选定模型后再批量导入。
- **火山方舟 Embedding 协议选型**：方舟 doubao-embedding-vision 系列（如 `doubao-embedding-vision-251215`）须选「方舟多模态」协议（走 `/embeddings/multimodal`，多条文本会合成一个向量，系统按单条请求自动适配）；文本版 embedding（`doubao-embedding-text-*` / `large-text-*`）官方已停止新增开通、直调报 NotFound，vision 系列为官方替代。其余服务商一律选「标准 OpenAI」协议。
- **AI 并发与网关超时**：全局 AI 并发上限 `vben.ai.max-concurrent`（默认 20）为**单实例**语义，多实例部署时整体上限 = 该值 × 实例数；反代部署时网关空闲超时必须大于后端 SSE 超时（120 秒），否则长思考轮次会被网关提前掐断（响应已携带 `X-Accel-Buffering: no` 禁用 nginx 缓冲）
- **数据加密密钥（VBEN_DATA_KEY）**：AI 的 API Key 以 AES-GCM 加密入库（`enc:` 前缀），密钥优先取环境变量 `VBEN_DATA_KEY`（Base64 编码 32 字节），未设置时首次启动自动生成并持久化到用户主目录 `~/.vben/data-key`（docker 部署例外：未显式配置启动 fail-fast，容器内不自动生成）；密钥文件与环境变量值务必安全备份且不进 git——丢失后库中已加密 Key 将无法解密（需重新录入）。存量明文 Key 在启动时自动加密迁移（幂等可重跑，日志输出迁移行数）
- **邮件发送排查**：服务商明确返回收件账号不存在时，页面提示「邮箱不存在，请检查邮箱地址后重新发送」；其他错误区分 SMTP 认证失败、连接失败、响应超时、TLS 失败、收件地址被拒绝及服务商拒绝发送。后端 `Recovery email delivery failed` 日志只记录错误分类、异常类型和可用的 SMTP 状态码，不记录邮箱、授权码、正文或验证码。
- **集成测试**：常规 `mvn test` 不依赖本地数据库。显式设置 `RECOVERY_INTEGRATION_TEST=true` 可在本地开发 PostgreSQL/Redis 上验证真实 HTTP 绑定、找回、旧令牌失效和 Lua 验证码并发消费；邮件投递器被替换为测试实现，临时账号自动清理，不向真实邮箱发信。

### 安全红线（部署/公开前必做）

1. **更换 JWT 密钥**：`application.yml` 中 `vben.jwt.*-token-secret` 是占位值，生产必须替换为至少 32 字节随机串，且 access/refresh 使用不同密钥
2. **大模型 Key 安全**：优先在「模型配置」页添加模型（Key AES-GCM 加密入库、接口回显脱敏、编辑留空不修改；密钥自动生成至 `~/.vben/data-key`，docker 部署需显式注入 `VBEN_DATA_KEY` 并安全备份，见注意事项）；yml 兜底 Key 只走环境变量（`${DEEPSEEK_API_KEY:}`，无默认值），本地启动需 `setx DEEPSEEK_API_KEY "<你的Key>"` 后重开终端；**历史提交中出现过旧 Key，公开仓库前必须到 DeepSeek 控制台作废**
3. **修改默认账号密码**：vben / stockAdmin 等种子账号仅用于演示
4. 数据库密码、Cookie 安全策略（`same-site`/`secure`）按部署形态调整：本地 http 用 `Lax + false`，https 跨域部署用 `None + true`
5. 生产配置切 `application-prod.yml`（MySQL），关闭 MyBatis-Plus SQL 控制台打印；prod 已自动关闭 API 文档端点

### 开发须知（踩坑经验）

- **先起 Docker 再起后端**：PostgreSQL 跑在容器 `vben5`（端口 5444）、Redis 跑在容器 `vben-redis`（端口 6379），任一容器未启动后端都会直接失败
- **Redis 不要随意 FLUSHALL**：token 版本号与在线会话存于 Redis，清空会让已"踢下线/改密"用户的旧 token 重新变为有效（回到自然过期语义）
- **前端端口固定用 5777**：后端 CORS 白名单只放行 `localhost:5777` / `5666`（`application.yml > vben.cors`），换端口会被拦截
- **不要用数据库触发器填充时间字段**：Spring SQL 初始化器按分号切 SQL 会截断 PostgreSQL `$$...$$` 函数体，createTime/updateTime 由 `MetaObjectHandler` 在应用层自动填充
- **AI 会话窗口必须按轮截断**：禁止按消息条数硬切（会把 `tool_calls` 与 `tool` 结果拆散导致上游 400），窗口逻辑见 `front/apps/web-ele/src/components/ai-assistant/context-window.ts`
- **前端按钮权限**：新增按钮时必须配套使用 `v-access:code` 指令 + 菜单管理里登记权限码
- **多根节点组件**：在 `<Transition>`/`<KeepAlive>` 内使用的组件必须有单一根元素，否则动画与属性继承失效
- **文件上传/下载**：下载接口 `GET /file/{id}/content` 需登录（未加入 JwtAuthFilter 白名单）；扩展名白名单不校验文件魔数，生产部署请在 Nginx 层禁止上传目录执行脚本，且大文件场景建议改为对象存储签名直链；本地存储目录默认 `./files`（已加入 .gitignore）
- **WebSocket 跨实例广播**：站内通知与 IM 聊天的实时推送统一经 `WsRedisBroadcaster` 走 Redis pub/sub 频道 `vben:ws:push`（信封 `{kind, userId, payload}`）广播，各实例订阅后本地按 userId 分发——多实例横向扩容时任意实例产生的消息都能送达连在其它实例上的客户端；单实例同一代码路径（发布者自身也经广播回调本地推送）；推送失败仅告警不影响落库主流程；nginx 反代 `/api/` 已带 WS 升级头

### 生产部署 Checklist

- [ ] 更换 JWT 密钥、数据库密码、所有默认账号密码
- [ ] 显式注入 `VBEN_DATA_KEY` 环境变量（`openssl rand -base64 32`，安全备份不进 git）——docker 部署未配置时后端启动直接失败（容器内不自动生成）；确认模型配置 API Key 已加密（库中为 `enc:` 前缀）
- [ ] 在「模型配置」页添加并激活模型（建议再启用一条备选配置，主配置故障自动切换），或注入 `DEEPSEEK_API_KEY` 环境变量兜底（yml 无默认值）；作废历史提交中暴露过的旧 Key
- [ ] 确认 `vben.captcha.echo-enabled` 为 false（prod 默认关闭，勿在 prod 开启验证码回显）
- [ ] 数据库以 PostgreSQL 为准（`schema-postgres.sql`）；`application-prod.yml` 中的 MySQL 配置仅为预留，未经验证，生产部署请改写为 PostgreSQL 或先完成验证
- [ ] 演示/交付环境可直接用根目录 `docker compose up -d`（docker profile：PostgreSQL 自动建库 + 安全开关关闭）；生产公网部署请另行评估并更换全部演示默认值（PG 密码可用 `POSTGRES_PASSWORD` 覆盖）
- [ ] 前端 `pnpm build:ele` 产物走 nginx（构建产出 .gz/.br 预压缩文件，nginx 配置已开 `gzip_static` 直接发送），`/api` 反代到 8080；确认 nginx 对 SSE 未开启缓冲（响应已带 `X-Accel-Buffering: no`）且网关空闲超时 > 120 秒
- [ ] Cookie `same-site=None + secure=true`
- [ ] 关闭 SQL 日志与 debug 级别日志

## 相关文档

- [变更归档](openspec/changes/archive/) —— 每个功能的 proposal / design / spec / tasks 全过程记录
