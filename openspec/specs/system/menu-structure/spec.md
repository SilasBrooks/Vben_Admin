# system/menu-structure Specification

## Purpose
定义后台侧边栏的顶层菜单分组结构与各业务页面的归属目录：AI 相关页面统一收拢到「AI 平台」一级目录，系统管理目录只保留纯系统功能，保证信息架构清晰、菜单与权限码 seed 数据（DatabaseSeeder 与存量库 upgrade SQL）两处一致。

## Requirements

### Requirement: 顶层菜单分组结构

后台侧边栏 SHALL 按以下顶层分组组织菜单：仪表盘、系统管理、AI 平台、消息聊天、系统监控。「AI 平台」目录 SHALL 作为一级目录存在（C 型菜单，路由前缀 `/ai`，排序位于系统管理之后、系统监控之前，super/admin 可见），其下 SHALL 收拢且仅收拢以下 4 个叶子菜单（相对顺序固定）：模型配置（System:Llm:*）、Embedding 配置（System:Emb:*）、知识库（Kb:Doc:*）、AI 技能（System:Skill:*）。「系统管理」目录 SHALL 只保留纯系统功能菜单：用户管理、角色管理、菜单管理、部门管理、数据字典、文件管理、公告发布。「检索评测」菜单（SystemKbEval 与 `Kb:Eval:*` 权限码）MUST NOT 出现在任何目录中。「精排配置」菜单（SystemRerank 与 `System:Rerank:*` 权限码）MUST NOT 出现在任何目录中。4 个 AI 菜单的页面路由路径（`/system/llm`、`/system/embedding`、`/system/kb`、`/system/skill`）MUST 保持不变（仅菜单树重挂父节点）。菜单标题 SHALL 走 vue-i18n key（`page.ai.title` 等）且中英语言包同构；种子数据 MUST 在 DatabaseSeeder 与存量库 upgrade SQL 两处保持一致。

#### Scenario: 侧边栏分组

- **WHEN** super 或 admin 角色用户登录后查看侧边栏
- **THEN** 「AI 平台」为独立一级目录，展开后依次为模型配置、Embedding 配置、知识库、AI 技能；「系统管理」下无任何 AI 菜单，也无检索评测与精排配置

#### Scenario: AI 页面路由不变

- **WHEN** 用户从 AI 平台目录点击「知识库」菜单
- **THEN** 进入的页面地址仍为 `/system/kb`，功能与重挂前一致

#### Scenario: 语言包同步

- **WHEN** 用户将语言切换为 English 后查看侧边栏
- **THEN** AI 平台目录与 4 个子菜单标题同步显示英文（AI Platform 等）

#### Scenario: 存量库升级一致

- **WHEN** 对存量库执行本变更 upgrade SQL 并重启服务
- **THEN** 菜单树结构与 DatabaseSeeder 全新初始化的库一致（AI 平台目录 + 4 子菜单、无检索评测、无精排配置）
