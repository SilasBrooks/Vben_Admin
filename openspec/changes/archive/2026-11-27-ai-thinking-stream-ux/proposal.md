# ai-thinking-stream-ux

## Why

AI 助手对话框存在三个体验问题（对齐豆包 / DeepSeek / 通义千问等主流对话产品 2026 年交互形态）：

1. **思考过程不可见**：思考型模型（DeepSeek-R1 / GLM-4.5+ / Qwen3 thinking 等）经 OpenAI 兼容协议流式输出的 `reasoning_content` 分片在后端被丢弃，前端只能显示静态「思考中」直到正文首片段到达，用户不知道模型在做什么、要等多久。
2. **发送后不滚动**：发送消息后强制滚动写在整条流结束之后（`await send()` 返回才执行），用户滚轮停在消息区上方时，自己刚发的消息与「思考中」气泡不可见，直到回答完全结束才跳到底部。
3. **不够「流式」**：正文 delta 按上游分片节奏整块出现，缺少主流产品平滑的打字机逐字渲染效果。

## What Changes

- 后端 LLM 流式解析层透传 `reasoning_content`（兼容 `reasoning` 字段名），经编排层新增 SSE 事件 `reasoning` 下发前端；仅流式透传，不进持久化协议历史。
- 前端消息状态机新增思考阶段：思考过程可折叠面板（思考中流式展开 → 正文开始后自动收起并显示用时，可手动展开回看），思考文本与正文均按打字机节奏平滑渲染。
- 滚动行为修正：用户主动发送后立即滚动到底部；流式中用户上翻时消息区底部出现「回到底部」悬浮按钮，点击恢复跟随。
- 助手消息渲染样式对齐主流对话产品：去助手气泡底色（头像 + 正文直接排在面板底色上），面板与正文区加宽，用户消息保留气泡。

## Capabilities

- `ai/assistant`：MODIFIED「流式对话协议」「消息区自动滚动跟随」「Markdown 渲染与 XSS 防护」；ADDED「思考过程展示与平滑流式渲染」

## Impact

- 后端：`StreamHandler`、`LlmClient`、`AiChatSink`、`AiChatService`、`AiController.SseChatSink`
- 前端：`api/ai/chat.ts`、`components/ai-assistant/`（use-ai-chat.ts、AiAssistant.vue、MarkdownContent.vue、新增 use-typewriter.ts）、`locales/langs/{zh-CN,en-US}/ai.json`
- 协议：`/ai/chat` SSE 新增事件 `reasoning`（增量事件，向后兼容，旧前端忽略未知事件）
- 无表结构变更、无权限码变更、无菜单变更
