## 后端：移除检索评测模块

- [x] 删除 `service/src/main/java/com/vben/service/module/ai/kb/KbEvalService.java`、`KbEvalController.java`
- [x] 删除 `module/ai/kb/entity/KbEvalSet.java`、`KbEvalCase.java`、`KbEvalRun.java`
- [x] 删除 `module/ai/kb/mapper/KbEvalSetMapper.java`、`KbEvalCaseMapper.java`、`KbEvalRunMapper.java`
- [x] 删除 `service/src/test/java/com/vben/service/module/ai/kb/KbEvalServiceTest.java`
- [x] `messages.properties` / `messages_en_US.properties` 删除全部 `error.kbEval.*` key（各 12 条）
- [x] 全局检索确认无 KbEval / Kb:Eval 残留引用（import、权限码、README）

## 后端：菜单结构调整

- [x] `DatabaseSeeder.java`：删除 SystemKbEval 菜单块与 systemSet 中的 kbEval 相关条目
- [x] `DatabaseSeeder.java`：新增 AI 平台 catalog（AiPlatform / page.ai.title / ant-design:cluster-outlined / order 9200 / /ai / authority super,admin），5 个 AI leaf 菜单 parent 改挂 aiCatalogId、order 改 1~5，systemSet 加入 aiCatalogId
- [x] `schema-postgres.sql`：删除 sys_kb_eval_set / sys_kb_eval_case / sys_kb_eval_run 三表定义段
- [x] `AiSystemTools.MENU_TITLE_ZH`：新增 `page.ai.title → AI 平台`，删除 `page.system.kbEval` 条目
- [x] 新建 `db/upgrade-20261119-remove-kb-eval-ai-catalog-postgres.sql`（幂等）：删 sys_role_menu 授权 → 删 Kb:Eval:* 权限码 → 删 SystemKbEval 菜单 → DROP 三表（run → case → set 顺序）→ `WHERE NOT EXISTS` 建 AI 平台目录 → 按 menu_name 重挂 5 菜单 parent_id/order_num → 为 super/admin 角色插入目录授权

## 前端：移除检索评测 + 语言包同步

- [x] 删除 `front/apps/web-ele/src/views/system/kb-eval/`（index.vue / set-form.vue / case-form.vue / run-report.vue）
- [x] 删除 `front/apps/web-ele/src/api/system/kbEval.ts`
- [x] 删除 `locales/langs/zh-CN/kbEval.json` 与 `en-US/kbEval.json`
- [x] `locales/langs/{zh-CN,en-US}/page.json`：删除 `system.kbEval`，新增 `ai: { title: 'AI 平台' / 'AI Platform' }`
- [x] `locales/langs/{zh-CN,en-US}/dashboard.json`：删除 `workspace.nav.kbEval`
- [x] `views/dashboard/workspace/index.vue`：删除检索评测快捷入口条目（L80）

## 文档同步

- [x] README.md：删除功能清单「检索评测」行；「模型配置 / 知识库 / 精排配置 / Embedding 配置 / AI 技能」行的菜单位置改为「AI 平台 → …」；注意事项更新存量库升级 SQL 清单（追加新 upgrade SQL、移除 kb-eval 相关表名描述）与「项目亮点」相关表述

## 验证

- [x] 后端：`service/` 下 `mvn -q compile` 通过；`mvn test` 全绿（确认 KbEvalServiceTest 移除后无引用残留）
- [x] 前端：`front/` 下 `pnpm check:type` 通过
- [x] 存量库（vben5 容器）执行新 upgrade SQL 重跑两次验证幂等；重启后端走查侧边栏：AI 平台目录 5 菜单可达、系统管理无 AI 菜单、无检索评测入口
- [x] 全新空库启动冒烟：DatabaseSeeder 初始化后菜单树与存量库升级结果一致
- [x] 中英语言切换走查 AI 平台目录标题与 5 个子菜单标题
- [x] 归档 openspec 变更（sync delta → archive）
