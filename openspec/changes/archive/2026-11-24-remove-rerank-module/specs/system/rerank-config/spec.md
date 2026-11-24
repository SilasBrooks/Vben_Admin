# system/rerank-config Delta

## REMOVED Requirements

### Requirement: Rerank 模型配置管理

**Reason**: 精排层整体移除——当前项目规模下 RRF 双通道融合排序已满足检索质量要求，精排无可用上游且连通测试持续失败，功能形同虚设，维护成本大于收益（见 proposal.md - Why）。

**Migration**: 无替代能力。检索链路回归固定 RRF 融合 Top-K 排序；存量库执行本变更 upgrade SQL 删除 `sys_rerank_config` 表与 SystemRerank 菜单及 `System:Rerank:*` 权限码，表内历史配置数据一并删除（无需迁移）。

### Requirement: 精排连通测试

**Reason**: 随精排配置能力整体移除，连通测试依附于精排配置存在，无独立保留价值。

**Migration**: 无替代能力。Embedding 配置与模型配置的连通测试不受影响，继续提供。

### Requirement: 前端精排配置页面

**Reason**: 随精排配置能力整体移除，「AI 平台」目录下不再提供精排配置页面。

**Migration**: 无替代能力。页面路由 `/system/rerank` 随菜单删除而失效，前端删除对应视图目录、API 封装与语言包。
