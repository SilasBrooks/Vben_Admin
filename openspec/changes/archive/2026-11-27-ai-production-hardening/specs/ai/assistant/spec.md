# ai/assistant Delta

## MODIFIED Requirements

### Requirement: 流式对话协议

前端 MUST 通过 `POST /api/ai/chat` 与后端以 SSE 通信，事件类型固定五种：`delta`/`toolcall`/`citations`/`done`/`error`。模型凭据 MUST 仅存后端，任何响应 MUST NOT 含 Key 明文。底层大模型解析顺序与主备切换语义 MUST 遵循 system/llm-config「全局唯一激活」需求（主配置 → 备选链 → yml 兜底仅在库中无可用配置时使用）；解析在每次对话开始执行一次，配置变更 MUST 无需重启即时生效；备选链全部失败 MUST 返回可读中文错误；并发达上限时 MUST 立即返回「繁忙」提示（见 ai/runtime-reliability）。前端 MUST 使用 fetch + ReadableStream 读流，并在发起新请求或清空会话时中断上一条未完成的流。

#### Scenario: 普通问答流式输出

- **WHEN** 用户发送与系统操作无关的问题
- **THEN** 回复文字以打字机方式逐段出现在助手气泡中，结束后收到 done 事件

#### Scenario: 对话使用激活配置

- **WHEN** 管理员在模型配置页将激活配置从 A 切换为 B
- **THEN** 此后的 AI 对话 MUST 使用 B 配置的接口地址、Key 与模型发起请求，全程无需重启服务

#### Scenario: AI 服务未配置

- **WHEN** 后端既无激活模型配置、可用备选、yml 兜底也未配置 API Key
- **THEN** 前端收到 error 事件并在气泡中显示"AI 服务未配置"类提示（引导至系统管理-模型配置），不抛出未捕获异常

#### Scenario: 激活配置不可用不静默降级

- **WHEN** 主配置的接口地址无法连接，且备选链中不存在任何已启用配置（yml 兜底也未配置）
- **THEN** 前端收到 error 事件并显示「AI 服务暂时不可用」类可读错误，系统 MUST NOT 静默改用兜底配置应答

#### Scenario: 主配置失败按备选链自动切换

- **WHEN** 主配置的接口地址无法连接，且备选链中存在已启用的配置 C
- **THEN** 本次对话自动改用 C 完成流式应答，用户无感知；备选链与兜底全部失败时才收到 error 事件

#### Scenario: 并发超限返回繁忙提示

- **WHEN** 全局并发对话数已达上限时用户发起对话
- **THEN** 立即收到 error 事件的「AI 服务繁忙，请稍后再试」提示，不进入排队
