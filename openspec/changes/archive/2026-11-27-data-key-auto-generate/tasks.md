## 1. 密钥来源解析（system/llm-config）

- [x] 1.1 新增 `module/ai/common/DataKeyProvider`：显式配置优先 → 复用 `~/.vben/data-key` → SecureRandom 自动生成写盘（含来源日志、损坏文件可读报错、docker profile fail-fast）
- [x] 1.2 新增 `module/ai/common/AiKeyConfig`：`@Bean` 装配 AiKeyCipher；`AiKeyCipher` 去 `@Component` 并更新 javadoc（构造签名与加解密逻辑不动）
- [x] 1.3 `bootstrap/AiKeyMigrator` javadoc 前提措辞同步（fail-fast 判定移至 DataKeyProvider）
- [x] 1.4 `application.yml` `vben.security.data-key` 注释同步自动生成语义
- [x] 1.5 新增 `DataKeyProviderTest`（@TempDir）：自动生成并写盘 32 字节、跨调用复用同值、显式配置优先、显式配置含 docker profile 正常使用、docker profile 缺省 fail-fast

## 2. 文档同步

- [x] 2.1 `docs/data-key-backup.md`：新增自动生成说明与 `~/.vben/data-key` 备份位置；openssl 手动生成降级为「显式指定/恢复」路径
- [x] 2.2 `README.md`：快速开始密钥步骤改为「零配置自动生成」（openssl/setx 保留为可选）、注意事项与部署 Checklist 措辞同步（docker 仍 fail-fast 不放松）
- [x] 2.3 `AGENTS.md` 第 1 节数据密钥描述同步

## 3. 验证与归档

- [x] 3.1 `mvn -q compile` + `mvn test` 全绿（AiKeyCipherTest 等既有测试零改动通过）
- [x] 3.2 本地实测：清空环境变量启动 → `~/.vben/data-key` 生成（44 字符 Base64）且启动正常；重启复用同钥（日志「来源：本地密钥文件」、Started 正常）；AiKeyMigrator 对全 `enc:` 存量零改动；测试后已删除该文件（本机显式环境变量继续生效）
- [x] 3.3 归档 openspec 变更（`openspec validate data-key-auto-generate --strict` 通过 → `openspec archive data-key-auto-generate --yes`，sync delta → archive）
