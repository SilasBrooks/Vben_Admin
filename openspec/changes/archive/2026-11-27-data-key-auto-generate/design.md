## Context

现有实现：`AiKeyCipher` 构造器 `@Value("${vben.security.data-key:}")` 注入密钥，空值/非法 Base64/非 32 字节一律 fail-fast（与 Redis fail-fast 惯例一致）；`AiKeyMigrator`（ApplicationRunner）启动时把存量明文 Key 加密回写。所有运行时注入点（SysLlmConfigService / SysEmbeddingConfigService / ActiveLlmResolver / ActiveEmbeddingResolver / AiKeyMigrator）均为 Lombok 构造注入单 bean；单测（AiKeyCipherTest 等 3 处）直构 `new AiKeyCipher("base64串")`。docker-compose 以 `SPRING_PROFILES_ACTIVE: docker` 运行并透传 `VBEN_DATA_KEY: "${VBEN_DATA_KEY:-}"`（宿主未设置时容器内为空串）。

关键约束：
- 密钥 MUST NOT 进 git、不进日志；丢失后库中已加密 Key 需重新录入（既有共识，非数据灾难）
- dev 环境 PG 是机器级单例容器 `vben5`——同一台机器上多个 checkout 共享同一库
- 容器内仅 `files/` 是持久 volume，容器可执行层与工作目录随重建丢弃

## Goals / Non-Goals

**Goals:**
- 新 clone / 新环境零配置启动：无需 openssl、无需 setx，首次启动自动生成密钥并持久化到用户本地
- 显式配置优先：已按文档 `setx VBEN_DATA_KEY` 的存量用户行为完全不变
- docker 生产部署安全语义不放松：缺省仍 fail-fast

**Non-Goals:**
- 不做密钥轮换/多密钥版本管理（当前单钥足够，轮换是独立能力）
- 不改加解密格式、脱敏、迁移逻辑与前端
- 不做 docker 容器内自动生成（文件持久化方案超出本次范围）

## Decisions

### D1：密钥文件放用户主目录 `~/.vben/data-key`

三个候选：项目工作目录 `.data-key`、用户主目录、容器外挂载。选用户主目录：①与 dev PG 容器 `vben5` 同为机器级单例，同机多 checkout / 重新 clone 后密钥稳定，不会出现「同一个库两把钥」；②天然在仓库之外，零 git 泄露风险，无需新增 .gitignore 规则；③与 `docs/data-key-backup.txt` 的「本地私有副本」心智一致。否决项目目录方案：工作目录随启动方式（mvn / IDE）漂移，且重新 clone 会静默换钥。

### D2：解析优先级 显式配置 > 密钥文件 > 自动生成

- 显式配置（`vben.security.data-key` 非空）→ 直接使用并打日志说明来源；非法值仍由 AiKeyCipher 校验 fail-fast（行为不变）
- 未配置 → 读 `~/.vben/data-key`：存在且合法（Base64 解码 32 字节）→ 复用；内容损坏 → 报含文件路径与恢复指引的可读错误（比 AiKeyCipher 的通用文案更可操作）
- 不存在 → SecureRandom 生成 32 字节 Base64 写盘（父目录 `~/.vben` 自动创建）→ 日志提示文件路径、勿删、丢失后果
- `provide()` 仅在 AiKeyCipher bean 装配时执行一次，无并发问题

### D3：docker profile 保持 fail-fast

容器内若静默生成密钥文件，写入可执行层不持久——容器重建即换钥，已加密 Key 全部不可解且无任何提示，比 fail-fast 更糟。判定：active profiles 含 `docker` 且显式配置为空 → 抛与原语义一致的可读 IllegalStateException（docker-compose 透传空串即命中）。compose 文件、部署 Checklist、`platform/docker-deploy` spec 均不动。

### D4：AiKeyCipher 去 @Component，AiKeyConfig @Bean 装配

密钥字符串须经 DataKeyProvider 计算后再进 AiKeyCipher 构造器，而 `@Value` 直注无法表达该解析链。用 `@Configuration` 提供 `@Bean AiKeyCipher aiKeyCipher(DataKeyProvider p)`：构造签名保持纯字符串，既有单测（3 个测试类直构）零改动；运行时注入点不变。DataKeyProvider 提供包级可见测试构造器（注入临时目录与 profile 数组），单测用 `@TempDir` 覆盖生成/复用/显式优先/docker fail-fast 五个场景。

## Risks / Trade-offs

- [密钥文件被删/换电脑导致旧密文不可解] → 与既有「环境变量丢失」后果一致，文档写明备份 `~/.vben/data-key`；自动生成日志明确提示勿删
- [同机多套项目共享同一把钥] → 与共享 dev 容器 `vben5` 的现状匹配，属有利行为；生产环境按部署 Checklist 显式注入独立环境变量
- [密钥文件权限] → 用户主目录默认继承 OS 用户隔离（Windows 单用户 NTFS / POSIX home 700），不额外做 chmod，避免跨平台复杂度
- [自动生成掩盖显式配置拼错] → 显式配置非法仍 fail-fast（AiKeyCipher 校验保留），不会静默回退文件
