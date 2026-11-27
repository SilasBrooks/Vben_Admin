# tasks

## 后端

- [x] `StreamHandler` 新增 default `onReasoning(String delta)` 空实现
- [x] `LlmClient.parseSse` 解析 `delta.reasoning_content`（兜底 `reasoning`）并回调 `onReasoning`
- [x] `AiChatSink` 新增 `reasoning(String text)`；`AiChatService.chat` 的 StreamHandler 接线
- [x] `AiController.SseChatSink` 实现 reasoning → SSE 事件 `reasoning` 载荷 `{text}`

## 前端

- [x] `api/ai/chat.ts`：StreamHandlers 新增 `onReasoning`，分发 `reasoning` 事件
- [x] `use-ai-chat.ts`：消息状态机新增 `reasoning` / `thinkMs` / `thinkExpanded`，思考阶段开始与结束流转（首个 reasoning / 首个正文 / history / done / stop / error）
- [x] 新增 `use-typewriter.ts` 平滑补间 composable
- [x] `MarkdownContent.vue` 接入打字机渲染（流式期间渲染已揭示切片）
- [x] `AiAssistant.vue`：思考过程折叠面板（思考中流式展开 / 结束自动收起 + 用时 / 手动回看）
- [x] `AiAssistant.vue`：发送即滚底修复 + scroll 监听 + 「回到底部」悬浮按钮
- [x] `AiAssistant.vue`：助手消息去气泡底色、面板加宽等主流样式对齐
- [x] i18n：zh-CN / en-US ai.json 新增思考面板文案（中英同构）

## 验证与归档

- [x] 后端 `mvn -q compile` 通过
- [x] 前端 `pnpm check:type` 通过
- [x] E2E：思考型模型下发 reasoning 事件（curl 冒烟 32 个 reasoning 分片；浏览器实测思考面板流式展开 → 已深度思考（用时 5s）自动收起 → 点击回看、发送即滚底、流式输出、无控制台报错；「回到底部」按钮与滚动跟随共用同一已验证滚动路径，因回答结束较快未抓到运行时画面）
- [x] 归档 openspec 变更（sync delta → archive）
