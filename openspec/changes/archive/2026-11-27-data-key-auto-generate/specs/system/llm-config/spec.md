# system/llm-config Delta

## MODIFIED Requirements

### Requirement: API Key 回显脱敏

配置列表与编辑回显 MUST 对 API Key 脱敏（长度 > 10 保留前 5 后 4，如 `sk-in****3456`，否则全 `*`），任何接口响应 MUST NOT 返回 Key 明文；Key 仅在服务端调用大模型时使用。库中 api_key MUST 以 AES-GCM 应用级加密存储（`enc:` 前缀标识），加密密钥的来源与解析规则 MUST 遵循「数据加密密钥来源」需求；存量明文 Key 在应用启动时 SHALL 自动加密迁移；运行时与连通测试解密 MUST 对调用方透明；日志 MUST NOT 打印任何 Key 原文或密文。

#### Scenario: 列表回显脱敏

- **WHEN** 具备 System:Llm:List 权限的用户查看配置列表
- **THEN** apiKey 列显示脱敏值（如 `sk-in****3456`），无明文

#### Scenario: 库中存储为密文

- **WHEN** 直接查询数据库 sys_llm_config 表的 api_key 列
- **THEN** 存储值为 `enc:` 前缀的 AES-GCM 密文，无明文 Key

## ADDED Requirements

### Requirement: 数据加密密钥来源

加密密钥 SHALL 为 Base64 编码的 32 字节随机值，按优先级解析：显式配置（环境变量 `VBEN_DATA_KEY`）优先；未设置时 SHALL 复用用户主目录密钥文件 `~/.vben/data-key`；该文件不存在时系统 SHALL 在首次启动自动生成并持久化，后续启动 MUST 复用同一密钥（新 clone 零配置开箱即跑，无需 openssl）。密钥值与密钥文件 MUST NOT 进 git；日志 MUST NOT 打印密钥值；密钥文件内容损坏时 MUST 返回含文件路径与恢复指引的可读错误；docker 运行 profile 下未显式配置时 MUST 保持启动 fail-fast（容器内文件不持久，MUST NOT 自动生成）。

#### Scenario: 新环境零配置自动生成

- **WHEN** 全新环境未设置 VBEN_DATA_KEY 且用户主目录无密钥文件，以非 docker profile 启动后端
- **THEN** 启动成功，系统自动生成 32 字节 Base64 密钥并写入 `~/.vben/data-key`，日志提示密钥文件路径、勿删与丢失后果

#### Scenario: 密钥文件跨启动复用

- **WHEN** 已存在 `~/.vben/data-key` 且未设置 VBEN_DATA_KEY 时再次启动后端
- **THEN** 复用文件中的同一密钥（不重新生成），日志说明密钥来源为本地密钥文件

#### Scenario: 显式配置优先

- **WHEN** VBEN_DATA_KEY 与 `~/.vben/data-key` 同时存在时启动后端
- **THEN** 使用环境变量值，密钥文件不被读取、不覆盖、不删除

#### Scenario: 密钥文件损坏可读报错

- **WHEN** 未设置 VBEN_DATA_KEY 且密钥文件内容不是合法的 32 字节 Base64 密钥时启动后端
- **THEN** 启动失败并返回含密钥文件路径与「可删除后重启自动重新生成」指引的可读错误

#### Scenario: docker profile 缺省 fail-fast

- **WHEN** docker 运行 profile 且未注入有效 VBEN_DATA_KEY 时启动后端
- **THEN** 启动失败并给出可读错误（必须显式设置 VBEN_DATA_KEY 及原因），MUST NOT 自动生成
