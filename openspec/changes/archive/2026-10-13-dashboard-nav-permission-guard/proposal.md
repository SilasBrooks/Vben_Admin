# dashboard-nav-permission-guard

## Why

工作台今日概况卡全部可点击跳转，但跳转目标页有权限门槛：无 `Monitor:Online:List` 权限的用户（如 stockAdmin）仍能看到「当前在线」卡（统计全员可见），点击却会跳入无权限页面，形成「统计可见但入口不可用」的不一致体验。数据显隐已在 dashboard-permission-filter 中按权限码过滤，跳转行为需与之对齐。

## What Changes

- 工作台今日概况卡增加目标页权限码声明，点击跳转前按当前用户权限码（`useAccessStore().accessCodes`，与 `v-access:code` 同源）校验，无权限时不响应点击（卡片统计仍全员可见，只是入口不可用）
- 各卡权限码：今日登录成功/失败 → `Monitor:LoginLog:List`；今日操作 → `Monitor:OperLog:List`；当前在线 → `Monitor:Online:List`；今日 AI 调用/Token → 无限制（分析页全员可见）
- 仅前端改动（workspace/index.vue），后端接口无变化

## Capabilities

- `platform/dashboard-stats`：MODIFIED 工作台卡片跳转权限约束

## Impact

- 代码：`front/apps/web-ele/src/views/dashboard/workspace/index.vue`
- 文档：README 仪表盘行补跳转权限说明；主 spec 同步
