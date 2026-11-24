## Context

当前 6 个 AI/RAG 菜单以 leaf 形式平铺在「系统管理」目录（System catalog，order 9000）下，order 8~13 与公告/模型配置等交错。菜单由 `DatabaseSeeder`（空库初始化）与 `db/upgrade-*.sql`（存量库补丁）两处维护，标题为 vue-i18n key（`page.system.*`），AI 对话的菜单名中文还原能力依赖 `AiSystemTools.MENU_TITLE_ZH` 映射。检索评测是独立全栈模块（前端 4 组件 + api + 语言包；后端 3 实体 3 Mapper + Service/Controller + 测试；3 张表 + 3 权限码 + 工作台快捷入口）。

关键约束：
- 顶层目录路由均为绝对路径，子菜单路径与目录路径无耦合（既有结构 Dashboard(/dashboard) → /workspace、Monitor(/monitor) → /monitor/oper-log 已验证目录重挂不影响子路由可达性）
- 工作台快捷入口按权限码显隐、按路径跳转（workspace/index.vue L79-81 引用 /system/kb、/system/kb-eval、/system/llm）
- 权限码 F 型挂在各自 leaf 菜单下，重挂 leaf 父节点时 F 型按钮权限自动跟随，无需逐条迁移

## Goals / Non-Goals

**Goals**
- 侧边栏信息架构重组：AI 平台目录收拢 5 菜单，检索评测全栈移除
- 种子数据两处（DatabaseSeeder / upgrade SQL）一致，i18n 与 MENU_TITLE_ZH 同步
- 变更后编译、测试、类型检查全绿

**Non-Goals**
- 不迁移 5 个页面的路由路径、视图目录、API 路径、权限码命名（避免大规模 churn，URL 对用户不可见）
- 不做评测数据导出/迁移（数据无留存价值）
- 不调整「系统管理」内纯系统功能菜单的顺序与结构
- 不清理历史 upgrade SQL（upgrade-20261012-kb-eval-postgres.sql 保留为历史记录，仅在其后追加新的 upgrade SQL 做反向操作）

## Decisions

**D1：菜单重挂而非路由迁移。** 5 个 AI 页面仅改 `sys_menu.parent_id` 与 `order_num`，路由路径 `/system/*`、组件路径 `/views/system/*`、API 路径 `/system/*` 全部不动。备选方案是把路由整体迁到 `/ai/*` 并移动 views/api 目录——语义更干净，但需要同步改 DatabaseSeeder、upgrade SQL、工作台快捷入口、api import 路径（含 ai-assistant 组件对 `#/api/system/kb` 的引用），churn 大且无功能收益，放弃。目录路由用 `/ai`，子菜单绝对路径指向 `/system/*` 与现有 Dashboard 模式一致。

**D2：AI 平台目录参数。** menu_name=`AiPlatform`，title key=`page.ai.title`（zh「AI 平台」/ en「AI Platform」），icon=`ant-design:cluster-outlined`（未占用），order=9200（System 9000 与 Monitor 9500 之间），path=`/ai`，redirect 指向首个子菜单 `/system/llm`，authority=`super,admin`（与 5 个子菜单一致，user/stock 角色不可见）。

**D3：子菜单 order 重排为 1~5。** 原 order 8~13 是系统管理目录内的相对序，重挂后保留会与新目录内语义不符；按原相对顺序映射为 模型配置 1、Embedding 2、知识库 3、AI 技能 4、精排 5。F 型权限码随 leaf 走，不需改 order。

**D4：评测移除采用「新增反向 upgrade SQL」而非修改历史文件。** 新增 `upgrade-20261119-remove-kb-eval-ai-catalog-postgres.sql`：删角色授权（sys_role_menu）→ 删 F 型权限码 → 删评测 C 型菜单 → DROP 三表（FK 依赖序 run → case → set）→ 幂等新建 AI 平台目录（`WHERE NOT EXISTS` 守卫）→ UPDATE 重挂 5 菜单 parent/order。全新空库走 DatabaseSeeder 修改（删除评测块 + 新增 catalog + 重挂），schema-postgres.sql 删除 kb_eval 三表定义段。

**D5：权限缓存残留不做强制清理。** 存量库删除角色授权后，Redis 中已缓存的用户权限码可能残留 `Kb:Eval:*` 直至 TTL 过期——对应接口已删除（请求 404），残留码无安全暴露面，不值得为此引入缓存清理步骤。登录态内的旧页签打开评测页会因路由不存在落到 404 兜底（保持侧边栏），可接受。

**D6：AiSystemTools.MENU_TITLE_ZH 同步增删。** 新增 `page.ai.title → AI 平台`，删除 `page.system.kbEval` 条目；AI 菜单树查询工具对重挂后的菜单树无需结构感知（按 key 还原中文标题的机制不变）。

## Risks / Trade-offs

- [存量库 5 个 AI 菜单被管理员手工挪过位置] → UPDATE 按 menu_name 定位并强制重挂，手工调整会被覆盖；本项目管理约定存量库不加菜单只跑 SQL，可接受
- [目录 redirect `/system/llm` 在菜单树中父路径为 `/ai`，个别前端路由生成场景可能拼接出 `/ai/system/llm`] → 验证时以真实登录走查 5 个菜单可达性；Dashboard 目录已有同模式先例，风险低
- [用户旧标签页停留评测页] → 动态路由注册不到该路径，落入全局 404 兜底（BasicLayout 包裹，不白屏）
- [schema-postgres.sql 与 seeder 双处维护漏改] → tasks 中拆为独立可勾选项，验证步骤含 `mvn test`（seeder 相关测试）与全新库启动冒烟

## Migration Plan

1. 代码合并后，存量库手工执行新 upgrade SQL（幂等可重跑）
2. 重启后端（全新空库由启动 SQL + DatabaseSeeder 自动获得新结构）
3. 回滚：git revert 代码 + 重新执行历史 upgrade-20261012-kb-eval-postgres.sql 可恢复评测模块（评测数据不可恢复，需从备份取）

## Open Questions

无。
