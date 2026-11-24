## Why

Rerank 精排层在当前项目规模下无实际收益：知识库文档量级小、RRF 双通道融合排序已满足检索质量要求，精排层反而引入了额外分支（召回放宽参数、rerankScore 字段链路、降级路径）。实际使用中精排配置的连通测试持续报错且无可用上游，功能形同虚设；其维护成本（菜单 SQL 双处同步、中英语言包、5 个权限码、配置页 CRUD、检索管线分支、测试）明显大于收益，属于过度工程，应整体移除。

## What Changes

- **BREAKING** 移除「精排配置（Rerank）」模块全栈：
  - 后端删除 `module/ai/rerank` 整包（RerankClient / RerankEndpoint / RerankConfigController / SysRerankConfig / SysRerankConfigService / SysRerankConfigMapper / ActiveRerankResolver）与 RerankClientTest；删除 `error.ai.rerank.*` 消息 key（中英）
  - 检索管线回归固定 RRF 融合序：KbSearchService 删除精排层与召回放宽逻辑（召回宽度回退为 Top-K），KbSearchHit 删除 rerankScore 字段，KbSearchServiceTest 同步调整
  - AiSystemTools.MENU_TITLE_ZH 移除 `page.system.rerank`；GlobalExceptionHandler 中 AiUpstreamException 注释去掉 Rerank（handler 本身保留，LLM/Embedding 仍依赖）
  - 前端删除 views/system/rerank/（index.vue / rerank-form.vue）、api/system/rerank.ts、rerank 语言包（中英）、page.json 的 `system.rerank` key、kb.json 的 `rerankScore` key（中英）；kb.ts 删除 rerankScore 字段、kb-search.vue 删除精排分标注
  - 数据库删除 sys_rerank_config 表与 SystemRerank 菜单、`System:Rerank:*` 5 个权限码及角色授权（DatabaseSeeder + 存量库 upgrade SQL + schema-postgres.sql）；AI 平台目录下剩余 4 菜单重排 order 1~4
  - openspec spec 同步：system/rerank-config 整体 REMOVED；ai/knowledge-base、ai/assistant、system/menu-structure MODIFIED
- README 同步：删除「精排配置」功能行，项目亮点与知识库行去掉精排链路描述，注意事项删除「精排（Rerank）语义」行、更新存量库升级 SQL 清单与 AI 平台菜单描述

## Capabilities

### Removed Capabilities

- `system/rerank-config`: Rerank 模型配置管理 / 精排连通测试 / 前端精排配置页面 3 条 Requirement 整体移除，精排层不复存在

### Modified Capabilities

- `ai/knowledge-base`: REMOVED 混合检索（含可插拔精排层段落与 3 条精排 Scenario）；ADDED 混合检索与 RRF 融合排序——固定返回 RRF 融合分降序 Top-K，MUST NOT 引入第二阶段重排层
- `ai/assistant`: 知识库引用溯源卡片 MODIFIED——出处得分字段去掉「有精排时为精排得分」描述，固定为 RRF 融合分
- `system/menu-structure`: 顶层菜单分组结构 MODIFIED——「AI 平台」目录收拢菜单从 5 个减为 4 个（模型配置、Embedding 配置、知识库、AI 技能），移除精排配置及 `/system/rerank` 路由

## Impact

- 后端：`service/src/main/java/com/vben/service/module/ai/rerank/`（整包 7 文件删除）、`module/ai/kb/KbSearchService.java`、`module/ai/kb/KbSearchHit.java`、`bootstrap/DatabaseSeeder.java`、`module/ai/tool/AiSystemTools.java`、`common/GlobalExceptionHandler.java`（注释）、`resources/messages(.properties|_en_US.properties)`
- 数据库：`db/schema-postgres.sql` 删 sys_rerank_config 段；新增 `db/upgrade-20261124-remove-rerank-module-postgres.sql`（幂等：删授权→删权限码→删菜单→DROP 表→重排 AI 平台菜单 order）
- 前端：`views/system/rerank/`、`api/system/rerank.ts`、`locales/langs/{zh-CN,en-US}/{rerank.json,page.json,kb.json}`、`api/system/kb.ts`、`views/system/kb/kb-search.vue`
- 测试：删除 RerankClientTest，调整 KbSearchServiceTest（删除精排相关用例）
- 验证：`mvn -q compile` + `mvn test`、`pnpm check:type`、菜单树 E2E 走查
