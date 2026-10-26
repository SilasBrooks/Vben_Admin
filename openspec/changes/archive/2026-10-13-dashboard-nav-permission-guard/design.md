# dashboard-nav-permission-guard 设计

## Context

dashboard-permission-filter 已实现服务端数据过滤 + 前端 null 显隐。遗留缺口：卡片点击跳转未校验目标页权限。「当前在线」卡是唯一「统计全员可见但目标页受限」的卡（其余监控卡有数据即有权限，AI 卡目标页全员可见），但为防未来新增卡片重现同类不一致，跳转校验做成统一机制而非仅特判在线卡。

## Goals

- 点击跳转统一按权限码守卫，与数据显隐（服务端过滤）解耦、与快捷入口 `v-access:code`（渲染期守卫）互补

## Non-Goals

- 不改变卡片显隐规则（在线卡统计仍全员可见）
- 不改后端接口

## Decisions

1. **前端守卫，非路由守卫**：卡片数量有限且权限码已在卡片数据中声明，在点击 handler 内用 `useAccessStore().accessCodes` 校验（`v-access:code` 指令是渲染期方案，用于点击行为不适用）；无权限时点击无反馈（不加禁用样式，保持统计可读性）
2. **code 字段声明在卡片数据中**：`statCards` 项增加 `code: string`（空串=无限制），判断函数 `canJump(code) = !code || accessCodes.includes(code)`；super 角色后端下发全部权限码，天然放行，无需特判
3. **不引入新工具函数**：单文件单处使用，内联判断即可

## Risks

- 低：纯前端交互约束，服务端页面路由本就有权限控制，最坏情况是无权限点击仍被路由层拦截
