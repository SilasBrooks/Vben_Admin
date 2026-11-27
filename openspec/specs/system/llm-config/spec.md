# system/llm-config Specification

## Purpose
TBD - created by archiving change add-llm-model-config. Update Purpose after archive.

## Requirements

### Requirement: 模型配置管理

系统 SHALL 提供模型配置管理接口（`/system/llm`）：分页查询（System:Llm:List）、新增（System:Llm:Add，幂等 + 限流）、编辑（System:Llm:Edit）、删除（System:Llm:Delete，审计）、激活（System:Llm:Activate，幂等 + 审计）。每条配置 SHALL 包含名称、接口地址 baseUrl、API Key、模型名、温度、maxTokens、超时秒数与启停状态；配置名 MUST 全局唯一；温度 MUST 在 [0,2] 区间。协议范围限定为 OpenAI 兼容协议（`/chat/completions`）。

#### Scenario: 名称重复拒绝
- **WHEN** 新增配置时提交已存在的名称
- **THEN** 返回 400 业务错误「模型名称「X」已存在」，不创建

#### Scenario: 编辑留空不覆盖 Key
- **WHEN** 编辑配置时 API Key 输入框留空提交
- **THEN** 库中原 Key 保持不变，接口回显仍为原脱敏值

### Requirement: API Key 回显脱敏

配置列表与编辑回显 MUST 对 API Key 脱敏（长度 > 10 保留前 5 后 4，如 `sk-in****3456`，否则全 `*`），任何接口响应 MUST NOT 返回 Key 明文；Key 仅在服务端调用大模型时使用。库中 api_key MUST 以 AES-GCM 应用级加密存储（`enc:` 前缀标识），加密密钥的来源与解析规则 MUST 遵循「数据加密密钥来源」需求；存量明文 Key 在应用启动时 SHALL 自动加密迁移；运行时与连通测试解密 MUST 对调用方透明；日志 MUST NOT 打印任何 Key 原文或密文。

#### Scenario: 列表回显脱敏

- **WHEN** 具备 System:Llm:List 权限的用户查看配置列表
- **THEN** apiKey 列显示脱敏值（如 `sk-in****3456`），无明文

#### Scenario: 库中存储为密文

- **WHEN** 直接查询数据库 sys_llm_config 表的 api_key 列
- **THEN** 存储值为 `enc:` 前缀的 AES-GCM 密文，无明文 Key

### Requirement: 全局唯一激活

系统 SHALL 提供激活接口：全局同时 MUST 仅存在一条激活配置（事务内全表清零后置目标行）。停用（enabled=0）的配置 MUST 拒绝激活；激活中的配置 MUST 拒绝删除。激活操作 MUST 无需重启即时生效。激活配置 SHALL 作为「主配置」，其余 enabled=1 的配置 SHALL 作为「备选链」（按创建顺序排列，管理页列表以主/备标记展示）；对话请求使用主配置失败（连接失败/认证失败/上游 5xx）时，系统 SHALL 自动按备选链顺序切换下一个已启用配置重试一次，切换后本次对话 MUST 固定使用该备选配置；备选链全部失败时 MUST 返回可读中文错误，MUST NOT 静默回退 yml 兜底配置。

#### Scenario: 激活互斥

- **WHEN** 先激活配置 A 再激活配置 B
- **THEN** 仅 B 处于激活状态（主配置），A 自动解除激活但作为备选继续参与备选链

#### Scenario: 停用配置不可激活

- **WHEN** 对 enabled=0 的配置调用激活
- **THEN** 返回业务错误，激活状态不变，且该配置不参与备选链

#### Scenario: 激活中配置禁删

- **WHEN** 删除当前激活的配置
- **THEN** 返回业务错误「该模型正在使用中，请先激活其他模型」，配置保留

#### Scenario: 主配置失败自动切换备选

- **WHEN** 主配置接口地址无法连接且备选链中存在已启用配置 C
- **THEN** 本次对话自动改用 C 完成应答，前端无感知；备选链全部失败时才返回可读错误

### Requirement: 连通测试

系统 SHALL 提供按配置 id 的连通测试接口（System:Llm:Edit，限流）：以非流式方式（`stream=false`、`max_tokens=1`）向该配置的接口地址发起真实请求，返回模型回复摘要与耗时；测试使用库中真实 Key。Key 无效时 MUST 返回可读中文错误；地址不可达时 MUST 返回连接失败类错误。

#### Scenario: Key 无效
- **WHEN** 对配置执行连通测试且该配置 Key 已失效
- **THEN** 返回「AI 服务 API Key 无效或已过期」类可读错误，含上游状态信息

#### Scenario: 地址不可达
- **WHEN** 对接口地址错误（无法建立连接）的配置执行连通测试
- **THEN** 返回「无法连接到接口地址」类错误，不暴露堆栈

### Requirement: 前端模型配置页面

前端 SHALL 在「AI 平台」目录下提供模型配置页面：列表（名称/模型/接口地址/脱敏 Key/状态/激活状态/创建时间）+ 新增/编辑弹窗（Key 用密码输入框，编辑时提示"留空则不修改"）+ 连通测试 + 激活（二次确认）+ 删除（激活中禁用），操作按钮分别以 `System:Llm:Add/Edit/Delete/Activate` 权限码控制。

#### Scenario: 无权限按钮隐藏
- **WHEN** 无 System:Llm:Activate 权限的账号进入模型配置页
- **THEN** 不渲染激活按钮

#### Scenario: 激活需确认
- **WHEN** 用户点击激活某配置
- **THEN** 出现二次确认弹框，确认后列表中该配置标记激活、其余配置自动解除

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
