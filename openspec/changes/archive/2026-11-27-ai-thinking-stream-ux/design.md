# design

## Context

- OpenAI 兼容流式协议中，思考型模型在 `choices[0].delta.reasoning_content` 逐片输出思考文本（DeepSeek、GLM、Qwen/dashscope）；OpenRouter 系用 `delta.reasoning`。两者均为可选字段，非思考模型不存在。
- 现有链路：`LlmClient.parseSse`（上游 SSE 解析）→ `StreamHandler`（onText/onToolCalls/onUsage）→ `AiChatService`（编排多轮工具调用）→ `AiChatSink` → `SseChatSink` → 前端 `ssePost` 事件分发。
- 前端滚动问题根因：`handleSend` 中 `await send(text)` 后才 `scrollToBottom(true)`，而 `send` 等待整条流（含超窗摘要，最长 30s）完成。
- 「不够流式」的体感来自上游分片到达节奏（突发大块）+ 前端直接整块渲染；主流产品在前端增加恒速补间（打字机）。

## Goals

- 思考过程全程可见：思考中流式展开，正文开始后自动收起为「已深度思考（用时 Ns）」，可手动展开回看。
- 正文与思考文本均平滑逐字渲染（恒速补间 + 积压自适应提速），体感与豆包 / DeepSeek 一致。
- 发送即滚底；流式中上翻不被拉回，出现「回到底部」按钮。
- 助手消息去掉气泡底色，对齐主流对话产品的阅读型排版。

## Non-Goals

- 不持久化思考文本进协议历史 / 本地存储摘要（思考文本随消息对象本地持久化仅为刷新恢复展示，不回传上游）。
- 不改变主备切换、工具编排、确认卡片 / 计划卡等既有语义。
- 不做多模型思考能力的开关配置（上游给什么就透传什么）。

## Decisions

1. **协议**：`StreamHandler` 加 default 空实现 `onReasoning(String delta)`（摘要 / 计划等既有调用方零改动）；`AiChatSink` 加 `reasoning(String text)`；SSE 事件名 `reasoning`，载荷 `{text}`，与 `delta` 对称。旧前端收到未知事件名自动忽略（`dispatchSseEvent` switch 无分支即跳过），向后兼容。
2. **字段解析**：`reasoning_content` 优先，`reasoning` 兜底；两者都取不到则不回调（非思考模型行为完全不变）。
3. **思考状态机**（前端消息对象）：新增 `reasoning`（累计文本）、`thinkMs`（思考耗时毫秒）、`thinkExpanded`（用户显式展开/收起，undefined = 默认态）。`thinking` 语义收窄为「思考阶段进行中」：首个 reasoning 分片到达即开始流式展示（默认展开），首个正文分片 / history / done / stop / error 到达即结束并记 `thinkMs`。默认态展开规则 = `thinking === true`，结束后默认收起。
4. **打字机补间**：新建 `use-typewriter.ts` composable（MarkdownContent 与思考文本两处复用）：目标文本单调增长，rAF 帧内按积压量自适应步进（`max(1, backlog/18)` 字/帧），流式结束立即补齐全量；非流式（历史恢复）直接全量。Markdown 渲染仍走 100ms 节流的整体重渲（对「已渲染切片」执行），不违反「MUST NOT 对每个 delta 单独完整解析」。
5. **滚动**：`handleSend` / `handleSuggestion` 在发起 send 后立刻 `scrollToBottom(true)`（不等 await）；消息区挂 scroll 监听维护「是否在底部附近」，非底部时渲染「回到底部」悬浮按钮（仅流式 / 有消息时），点击强制滚底恢复跟随。
6. **样式**：助手行去 `.ai-bubble--bot` 底色与边框（头像 + 内容平铺），正文区上限放宽；面板 400→440px；思考面板样式对齐 DeepSeek：浅色圆角块 + 头部（状态文案 + 用时 + 箭头）+ 正文（左侧竖线、灰字、13px）。

## Risks

- 思考分片可能非常大（部分网关整段一次下发）：打字机补间按积压自适应，天然兜住；补间上限速度随积压放大，不会无限滞后。
- 上游思考结束但正文迟迟不来（工具轮间隙）：`thinking` 仍为 true 时面板保持展开、头部显示「思考中」，行为正确。
- 旧会话恢复：存量消息无新字段，undefined 兼容默认态，不影响渲染。
