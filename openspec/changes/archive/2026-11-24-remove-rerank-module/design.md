## Context

精排层嵌在知识库检索管线中：`KbSearchService.search()` 在 RRF 融合后按激活 Rerank 配置走「召回放宽（min(max(k*4,16),30)）→ Rerank 打分 → 取 Top-K」分支，未配置/失败降级 RRF 序；`KbSearchHit.rerankScore` 一路透传到检索测试弹窗（kb-search.vue 精排分 tag）。精排配置本身是标准 CRUD 模块（`module/ai/rerank` 7 文件 + 配置页 + 菜单 5 权限码 + `sys_rerank_config` 表）。上一变更（remove-kb-eval-add-ai-catalog）刚把精排菜单重挂进「AI 平台」目录（order 5）。

关键约束：
- 菜单种子数据必须 DatabaseSeeder 与存量库 upgrade SQL 两处一致（AGENTS.md 约定）
- `KbChunkMapper.hybridSearch/vectorSearch` 的 LIMIT 参数即召回宽度，精排删除后该值直接取 Top-K
- `AiUpstreamException` 全局 502 handler 由 LLM/Embedding 共用，不能随 RerankClient 删除
- 今日已完成未提交的改动（检索评测移除等）与本变更无关，不得误伤

## Goals / Non-Goals

**Goals:**
- 精排模块全栈物理删除（后端整包 / 前端页面与语言包 / 数据库表与菜单），不留死代码与死字段
- 检索管线回归精排引入前的固定行为：RRF 融合序 Top-K，召回宽度 = Top-K
- 存量库幂等升级 SQL，与新库 DatabaseSeeder 结构一致（AI 平台 4 子菜单）

**Non-Goals:**
- 不改动检索双通道召回与 RRF 融合算法本身
- 不删除历史升级 SQL `upgrade-20261012-rerank-citation-postgres.sql`（历史归档，仅 README 清单文字说明被新 SQL 撤销）
- 不动 Embedding / 模型配置的连通测试能力
- 不提供配置级开关（「保留精排但默认关闭」已否决，见 proposal Why）

## Decisions

### D1：召回宽度回退为 Top-K（删除放宽参数）

`recall = rerank == null ? k : min(max(k*4,16),30)` 整段删除，直接 `recall = k`。放宽召回是精排专用参数（为重排提供更大候选池），无精排时保留无意义；回退后行为与精排引入前完全一致。备选「保留放宽不改」被否：残留无分支价值的 magic number，与 spec「召回宽度即最终 Top-K」表述冲突。

### D2：rerankScore 字段链路全删

`KbSearchHit.rerankScore`、前端 `KbSearchHit` 类型字段（kb.ts）、kb-search.vue 精排分模板分支与 `kb.rerankScore` 语言 key（中英）全部删除。唯一生产者已删，保留死字段会误导后续开发。检索测试弹窗保留融合分（score）+ 命中通道（matchType）展示，与本变更前基线一致。

### D3：存量库升级 SQL 幂等序（参照 upgrade-20261119 模式）

新增 `upgrade-20261124-remove-rerank-module-postgres.sql`，顺序：删 `sys_role_menu`（SystemRerank + `System:Rerank:%`）→ 删 F 权限码 → 删 SystemRerank C 菜单 → `DROP TABLE IF EXISTS sys_rerank_config` → 重排 AI 平台剩余 4 菜单 order 1~4（VALUES 定位 menu_name，对齐 DatabaseSeeder）。全部 `IF EXISTS / NOT EXISTS` 保护可重跑；重排仅更新 SystemLlm/SystemEmb/SystemKb/SystemSkill 四行，不触碰管理员自定义目录。

### D4：AiUpstreamException handler 保留、仅改注释

GlobalExceptionHandler L61 注释「AI 上游（LLM/Embedding/Rerank）」去掉 Rerank 字样；handler 与异常类本体不动（LLM/Embedding 上游错误仍需 502 语义）。

### D5：KbSearchServiceTest 改造而非删除

删除 rerankResolver/rerankClient 两个 mock 与 3 个精排用例（放宽召回断言 / 重排取 Top-K / 降级 RRF）；原「未配置精排：按 RRF 顺序截断」用例保留并改语义为「固定 RRF 融合序 Top-K」。构造器入参从 5 个减为 3 个（chunkMapper / embeddingResolver / embeddingClient）。

## Risks / Trade-offs

- [存量用户已打开的 `/system/rerank` 路由失效] → 全局 404 回退路由包 BasicLayout（侧边栏正常），显示 404 页可接受；升级指南写明「执行 SQL 后重启服务」（权限快照缓存随重启刷新，避免等待 5 分钟 TTL）
- [升级 SQL 漏跑导致菜单残留但接口 404] → 菜单点击后进入 404 页，可见可查；SQL 幂等可重复执行补跑
- [精排配置表数据丢失不可恢复] → 表内仅为可重建的模型配置（名称/地址/Key/模型名），无业务数据，接受直接 DROP
- [历史 README 升级清单仍列 rerank-citation SQL] → 仅文字冲突，README 同步说明精排部分由 20261124 SQL 撤销

## Migration Plan

1. 代码合并后：新库由 schema-postgres.sql + DatabaseSeeder 自动获得新结构（无 sys_rerank_config、AI 平台 4 菜单）
2. 存量库：手工执行 `upgrade-20261124-remove-rerank-module-postgres.sql`（幂等），重启后端服务
3. 回滚：无自动回滚 SQL（项目惯例）；如需回滚从 git 恢复代码 + 重执行历史 rerank 建表 SQL 与手工菜单 INSERT
