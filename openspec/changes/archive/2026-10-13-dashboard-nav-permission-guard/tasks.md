# dashboard-nav-permission-guard 任务清单

## 1. 前端

- [x] 1.1 `workspace/index.vue`：statCards 项增加目标页权限码（在线卡 `Monitor:Online:List`、登录卡 `Monitor:LoginLog:List`、操作卡 `Monitor:OperLog:List`、AI 卡空），点击 handler 用 `useAccessStore().accessCodes` 校验，无权限不响应跳转
- [x] 1.2 `pnpm check:type` 通过

## 2. 验证与收尾

- [x] 2.1 浏览器 E2E：无 `Monitor:Online:List` 权限账号点击「当前在线」卡停留原页不跳转；有权限账号点击「今日登录成功」卡跳转 /monitor/login-log
- [x] 2.2 README 仪表盘行补跳转权限说明
- [x] 2.3 `openspec validate dashboard-nav-permission-guard --strict` 通过 → `openspec archive dashboard-nav-permission-guard --yes`（归档前不 commit）
