# system/llm-config Delta

## MODIFIED Requirements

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

### Requirement: API Key 回显脱敏

配置列表与编辑回显 MUST 对 API Key 脱敏（长度 > 10 保留前 5 后 4，如 `sk-in****3456`，否则全 `*`），任何接口响应 MUST NOT 返回 Key 明文；Key 仅在服务端调用大模型时使用。库中 api_key MUST 以 AES-GCM 应用级加密存储（`enc:` 前缀标识，密钥来自环境变量、MUST NOT 进 git）；存量明文 Key 在应用启动时 SHALL 自动加密迁移；运行时与连通测试解密 MUST 对调用方透明；日志 MUST NOT 打印任何 Key 原文或密文。

#### Scenario: 列表回显脱敏

- **WHEN** 具备 System:Llm:List 权限的用户查看配置列表
- **THEN** apiKey 列显示脱敏值（如 `sk-in****3456`），无明文

#### Scenario: 库中存储为密文

- **WHEN** 直接查询数据库 sys_llm_config 表的 api_key 列
- **THEN** 存储值为 `enc:` 前缀的 AES-GCM 密文，无明文 Key
