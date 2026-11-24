## Why

知识库相关菜单（模型配置 / Embedding 配置 / 知识库 / AI 技能 / 精排配置 / 检索评测）平铺在「系统管理」目录下，与用户/角色/部门等纯系统功能混杂，侧边栏信息架构混乱。其中「检索评测」在当前项目规模（知识库文档量级小、模型切换低频）下无实际使用场景，维护成本（菜单 SQL 双处同步、语言包、权限码、代码）大于收益，属于过度工程。

## What Changes

- **BREAKING** 移除「检索评测」模块：
  - 后端删除 KbEvalService / KbEvalController / KbEvalSet|Case|Run 实体与 Mapper / KbEvalServiceTest，删除 `error.kbEval.*` 消息 key（中英）
  - 前端删除 kb-eval 页面（index/set-form/case-form/run-report）、api/system/kbEval.ts、kbEval 语言包（中英）、工作台 kbEval 快捷入口与 dashboard 语言包 key、page.json 的 system.kbEval key
  - 数据库删除 sys_kb_eval_set / sys_kb_eval_case / sys_kb_eval_run 三表与菜单、权限码（DatabaseSeeder + 存量库 upgrade SQL + schema-postgres.sql）
  - openspec spec 同步移除对应 3 条 Requirement
- 新建一级目录「AI 平台」（`/ai`，order 9200，super/admin 可见），收拢 5 个 AI 相关菜单：模型配置、Embedding 配置、知识库、AI 技能、精排配置（子菜单相对顺序不变）
  - 「系统管理」只留纯系统功能（用户/角色/菜单/部门/字典/文件/公告）
  - 5 个页面的路由路径、视图目录、API 路径均不变，仅菜单树重挂父节点
  - 同步 DatabaseSeeder、存量库 upgrade SQL、中英语言包（page.json 新增 ai.title）、AiSystemTools.MENU_TITLE_ZH（新增 page.ai.title、移除 page.system.kbEval）
- README「功能清单 / 注意事项」同步（删除检索评测行、更新菜单路径描述与存量库升级 SQL 清单）

## Capabilities

### New Capabilities

- `system/menu-structure`: 后台侧边栏顶层菜单分组结构——AI 平台目录收拢 5 个 AI 菜单、系统管理目录只留纯系统功能、检索评测菜单不复存在

### Modified Capabilities

- `ai/knowledge-base`: REMOVED 检索质量评测集管理 / 检索评测执行与指标 / 前端检索评测页面 3 条 Requirement；MODIFIED 前端知识库页面（页面归属从「系统管理」改为「AI 平台」）
- `system/llm-config`: MODIFIED 前端模型配置页面（页面归属改为「AI 平台」）
- `system/embedding-config`: MODIFIED 前端嵌入模型配置页面（页面归属改为「AI 平台」）
- `system/rerank-config`: MODIFIED 配置增删改查与前端精排配置页面（菜单位置描述改为「AI 平台」）
- `ai/agent-skills`: MODIFIED 前端 AI 技能页面（页面归属改为「AI 平台」）

## Impact

- 后端：`service/src/main/java/com/vben/service/module/ai/kb/`（评测 8 文件删除）、`bootstrap/DatabaseSeeder.java`、`module/ai/tool/AiSystemTools.java`（MENU_TITLE_ZH）、`resources/messages(.properties|_en_US.properties)`、`resources/db/schema-postgres.sql`
- 数据库：新增 `db/upgrade-20261119-remove-kb-eval-ai-catalog-postgres.sql`（幂等：DROP 三表、删菜单/权限码/角色授权、建 AI 平台目录并重挂 5 菜单）
- 前端：`front/apps/web-ele/src/views/system/kb-eval/`、`api/system/kbEval.ts`、`locales/langs/{zh-CN,en-US}/{kbEval.json,page.json,dashboard.json}`、`views/dashboard/workspace/index.vue`
- 不变项：5 个页面路由路径（/system/llm 等）、视图目录（views/system/*）、API 路径（/system/* 接口）均不动，工作台其余快捷入口无需修改
- 测试与验证：`mvn -q compile` + `mvn test`（删除 KbEvalServiceTest）、`pnpm check:type`、菜单树 E2E 走查
