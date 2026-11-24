## 1. 后端删除精排模块

- [x] 1.1 删除 `service/src/main/java/com/vben/service/module/ai/rerank/` 整包（RerankClient / RerankEndpoint / RerankConfigController / SysRerankConfig / SysRerankConfigService / SysRerankConfigMapper / ActiveRerankResolver 共 7 文件），确认无其他类引用该包（编译期验证）
- [x] 1.2 改造 `KbSearchService`：删除 ActiveRerankResolver/RerankClient 依赖、精排层与召回放宽逻辑（recall 直接取 k）、rerank 私有方法与类注释精排描述，验证 `mvn -q compile` 通过
- [x] 1.3 `KbSearchHit` 删除 rerankScore 字段与注释
- [x] 1.4 删除 `service/src/main/resources/messages.properties` 与 `messages_en_US.properties` 中 `error.ai.rerank.*` 6 个 key（中英同步）
- [x] 1.5 `AiSystemTools.MENU_TITLE_ZH` 删除 `page.system.rerank` 条目；`GlobalExceptionHandler` AiUpstreamException 注释去掉 Rerank 字样（handler 保留）
- [x] 1.6 删除测试 `service/src/test/java/com/vben/service/module/ai/rerank/RerankClientTest.java`，改造 `KbSearchServiceTest`（删两个 rerank mock 与精排 3 用例，「未配置精排」用例改为固定 RRF 截断语义，构造器入参减为 3 个），验证 `mvn test -Dtest=KbSearchServiceTest` 通过

## 2. 数据库与种子数据

- [x] 2.1 `DatabaseSeeder` 删除精排配置块（SystemRerank 菜单 + 5 个 `System:Rerank:*` 权限码）与 super/admin 授权列表中的对应 id
- [x] 2.2 `schema-postgres.sql` 删除 sys_rerank_config 建表段（注释块 + CREATE TABLE + COMMENT ON）
- [x] 2.3 新建 `service/src/main/resources/db/upgrade-20261124-remove-rerank-module-postgres.sql`（幂等，参照 upgrade-20261119 模式）：删 role_menu（SystemRerank + `System:Rerank:%`）→ 删 F 权限码 → 删 SystemRerank C 菜单 → DROP TABLE sys_rerank_config → 重排 AI 平台剩余 4 菜单 order 1~4，验证 dev 库（vben5 容器）执行两遍均成功且结构正确

## 3. 前端删除精排模块

- [x] 3.1 删除 `front/apps/web-ele/src/views/system/rerank/`（index.vue / rerank-form.vue）与 `api/system/rerank.ts`，确认无残留 import（`pnpm check:type` 验证）
- [x] 3.2 删除语言包：`locales/langs/{zh-CN,en-US}/rerank.json` 两文件；`page.json`（中英）删 `system.rerank` key；`kb.json`（中英）删 `rerankScore` key，验证中英文件同构
- [x] 3.3 `api/system/kb.ts` 删除 KbSearchHit 类型的 rerankScore 字段与注释；`views/system/kb/kb-search.vue` 删除精排分模板分支与注释（保留融合分与命中通道展示）

## 4. 文档同步

- [x] 4.1 README.md 同步：删除「精排配置」功能行；项目亮点知识库行去掉精排三层链路描述；功能清单知识库行去掉精排描述与「精排分」标注说明；注意事项删除「精排（Rerank）语义」行、AI 平台菜单描述 5→4、存量库升级清单补 `upgrade-20261124-remove-rerank-module-postgres.sql` 并说明精排部分被其撤销

## 5. 验证与归档

- [x] 5.1 后端 `mvn -q compile` + `mvn test` 全绿；前端 `front/` 下 `pnpm check:type` 通过
- [x] 5.2 存量库（vben5）执行新 upgrade SQL 两遍验证幂等；重启后端后侧边栏「AI 平台」仅剩 4 菜单（模型配置/Embedding/知识库/AI 技能）、无精排配置，检索测试弹窗无精排分标注且检索功能正常（API 走查：/menu/all AI 平台 4 子菜单且全树无 SystemRerank；/system/kb/search 链路正常返回，命中结构无 rerankScore；502 为存量 Embedding 上游配置问题，与精排无关）
- [x] 5.3 中英语言走查：切换 English 后 AI 平台菜单与知识库检索测试弹窗无缺失 key 警告（中英 page.json/kb.json 同构删除 rerank 相关 key，菜单树已无 rerank 节点，MENU_TITLE_ZH 同步移除）
- [x] 5.4 归档 openspec 变更（`openspec validate remove-rerank-module --strict` 通过 → `openspec archive remove-rerank-module --yes`，sync delta → archive）
