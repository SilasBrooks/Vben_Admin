# dashboard-nav-permission-guard delta

## MODIFIED Requirements

### Requirement: 工作台页面展示真实数据

工作台页面（/workspace）SHALL 以「今日视角 + 操作入口」定位展示：欢迎横幅（按当前时段问候 + 当前用户昵称 + 今日日期）、今日概况卡（今日登录成功、今日登录失败、今日操作、当前在线用户、今日 AI 调用、今日 AI Token；各卡可点击跳转对应管理页，AI 相关两卡跳转分析页；受监控权限控制的指标在接口返回 null 时 MUST NOT 渲染对应卡片）、近 14 天登录趋势折线图（受 `Monitor:LoginLog:List` 控制的数据，接口返回 null 时 MUST 隐藏该图表区块）、快捷入口导航（MUST 仅展示当前用户有权限访问的常用页面，按既有权限码用 `v-access:code` 控制显隐）、最近登录列表（受 `Monitor:LoginLog:List` 控制，接口返回 null 时 MUST 隐藏该列表区块，成败用 tag 标色），数据全部来自 summary 接口；工作台 MUST NOT 展示累计类规模指标卡（总用户/总角色等累计数据由分析页承载）。

卡片点击跳转 MUST 与目标页权限对齐：当前在线卡跳 `/monitor/online` 需 `Monitor:Online:List`、今日登录成功/失败卡跳 `/monitor/login-log` 需 `Monitor:LoginLog:List`、今日操作卡跳 `/monitor/oper-log` 需 `Monitor:OperLog:List`；无目标页权限时点击 MUST NOT 触发路由跳转（卡片统计展示不受影响）。跳转校验 MUST 使用当前用户权限码集合（与 `v-access:code` 同源），保证 super 角色天然放行。

#### Scenario: 用户打开工作台

- **WHEN** 已登录用户访问 /workspace
- **THEN** 页面渲染横幅、有权限的今日概况卡、登录趋势图、快捷入口与最近登录列表，数值与数据库实际数据一致
- **AND** 普通角色（无系统管理权限）同样可见非监控的今日概况统计，快捷入口仅显示其有权访问的页面

#### Scenario: 无监控权限的用户打开工作台

- **WHEN** 不具备 `Monitor:LoginLog:List` 与 `Monitor:OperLog:List` 权限的已登录用户访问 /workspace
- **THEN** 今日登录成功/失败/今日操作卡、登录趋势图、最近登录列表不渲染，页面仅展示当前在线、今日 AI 调用/Token 卡与快捷入口，无报错

#### Scenario: 无跳转权限的卡片点击不导航

- **WHEN** 不具备 `Monitor:Online:List` 权限的已登录用户在工作台点击「当前在线」卡
- **THEN** 页面不发生路由跳转，停留在工作台且无报错
- **AND** 卡片数值（在线人数统计）仍正常展示

#### Scenario: 有跳转权限的卡片点击正常导航

- **WHEN** 具备 `Monitor:LoginLog:List` 权限的已登录用户在工作台点击「今日登录成功」卡
- **THEN** 页面跳转至 /monitor/login-log

#### Scenario: 无 AI 调用记录时打开工作台

- **WHEN** 系统尚无任何 LLM 调用记录，已登录用户访问 /workspace
- **THEN** 今日 AI 调用与今日 AI Token 卡显示 0，页面其余部分正常
