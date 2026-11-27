## Why

新用户拉取项目后必须手动安装 openssl 并执行 `openssl rand -base64 32` 生成 `VBEN_DATA_KEY`，否则后端启动 fail-fast——Windows 并不自带 openssl，上手门槛高且报错只给指引不给兜底。该密钥本质是「本地数据加密因子」，dev 场景完全可以由后端在首次启动时自动生成并持久化到用户本地电脑，让新 clone 开箱即跑；显式配置仍保留给需要跨机迁移/生产部署的用户。

## What Changes

- 新增 `DataKeyProvider`（`module/ai/common`）：密钥解析优先级 = 显式配置（yml `vben.security.data-key` ← 环境变量 `VBEN_DATA_KEY`）> 用户主目录密钥文件 `~/.vben/data-key` > 首次启动自动生成（SecureRandom 32 字节 Base64）并写盘；后续启动复用同一文件，跨重启/重新 clone 稳定
- docker 运行 profile 保持缺省 fail-fast：容器内文件不持久（volume 仅挂载 `files/`），静默生成会在容器重建后换钥导致已加密 Key 不可解，比 fail-fast 更危险；docker-compose 与部署 Checklist 语义不变
- `AiKeyCipher` 去掉 `@Component` 改由 `AiKeyConfig` 以 `@Bean` 装配（构造签名与加解密逻辑零改动，既有单测直构不受影响）；文件内容损坏时给出含文件路径与「可删除后重启重新生成」的可读错误；`AiKeyMigrator` javadoc 措辞同步
- 文档同步：README（快速开始/注意事项/部署 Checklist）、`docs/data-key-backup.md`、`application.yml` 注释、`AGENTS.md` 第 1 节

## Capabilities

### Added Capabilities

（无）

### Modified Capabilities

- `system/llm-config`: API Key 加密存储的密钥来源 MODIFIED——显式环境变量优先，未设置时自动生成并复用用户主目录密钥文件；docker profile 缺省保持 fail-fast（`system/embedding-config` 的密钥来源句「与对话模型配置一致」自动跟随，无需单独 delta）

## Impact

- 后端：新增 `module/ai/common/DataKeyProvider.java`、`module/ai/common/AiKeyConfig.java`；`AiKeyCipher.java` 仅去 `@Component` 与 javadoc 更新；`application.yml` 注释；`bootstrap/AiKeyMigrator.java` javadoc
- 文档：`README.md`、`docs/data-key-backup.md`、`AGENTS.md`
- 测试：新增 `DataKeyProviderTest`（临时目录注入）；`AiKeyCipherTest` 等既有测试零改动
- 验证：`mvn -q compile` + `mvn test`；本地未配置环境变量启动 → `~/.vben/data-key` 自动生成 → 重启复用同钥
