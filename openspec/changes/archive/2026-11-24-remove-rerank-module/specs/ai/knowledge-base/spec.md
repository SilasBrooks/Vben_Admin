# ai/knowledge-base Delta

## REMOVED Requirements

### Requirement: 混合检索

**Reason**: 原 Requirement 含可插拔 Rerank 精排层段落与 3 条精排 Scenario（激活精排后重排序 / 未配置精排行为不变 / 精排上游故障降级）。精排层整体移除后这些行为不复存在，Scenario 级删减无法以 MODIFIED 表达（MODIFIED 必须携带全部既有 Scenario），故整条移除并以无精排版新需求「混合检索与 RRF 融合排序」全文替代（见 ADDED）。

**Migration**: 检索行为回归固定 RRF 融合 Top-K（新 ADDED 需求），接口路径、权限码（Kb:Doc:List）与返回字段（rrfScore/vecScore/matchType）均不变，前端检索测试弹窗与 AI 工具 search_knowledge 无需迁移调用方式。

## ADDED Requirements

### Requirement: 混合检索与 RRF 融合排序

系统 SHALL 提供混合检索接口（Kb:Doc:List）：输入查询文本，并行执行两路召回——①向量通道：经激活的 Embedding 配置向量化后按 pgvector 余弦距离取 Top-K；②全文通道：查询文本经应用侧分词后按 tsvector GIN 索引取 Top-K（仅命中完成状态文档）。两路结果 SHALL 按 RRF（Reciprocal Rank Fusion）融合排序，每条 SHALL 包含文档名、文档 id、块序号、正文、融合得分（rrfScore，越大越相关）、向量相似度（vecScore = 1 - 余弦距离）与匹配通道（matchType：`vector` 仅向量命中 / `fts` 仅全文命中 / `both` 双通道命中）。查询维度与库中向量维度 MUST NOT 一致性冲突（不一致时返回可读错误而非脏结果）。查询文本无有效分词 token（纯符号等）时 SHALL 退化为纯向量检索。知识库为空或检索无命中时 SHALL 返回空列表而非错误。检索 SHALL 固定返回 RRF 融合分降序的 Top-K，MUST NOT 引入任何第二阶段重排层（Rerank 精排已整体移除，召回宽度即最终 Top-K）。

#### Scenario: 精确关键词全文通道召回

- **WHEN** 库中已有「接入指南」文档，以其中精确出现的专有词「Vben-Admin-Deploy」检索
- **THEN** 全文通道命中相关段落并在结果中标记 matchType 含 `fts`，即使语义相似度不高也能进入 Top-K

#### Scenario: 双通道融合排序

- **WHEN** 某查询的向量 Top-K 与全文 Top-K 均命中同一片段
- **THEN** 该片段 matchType 为 `both`，RRF 双份加分后在结果中排名提升

#### Scenario: 融合得分与通道字段返回

- **WHEN** 执行任意混合检索
- **THEN** 每条命中包含 rrfScore、vecScore、matchType 字段，结果按 rrfScore 降序

#### Scenario: 纯符号查询退化

- **WHEN** 查询文本为「!!!」等无有效 token 的内容
- **THEN** 执行纯向量检索正常返回，不因空 tsquery 报错

#### Scenario: 空知识库返回空结果

- **WHEN** 未上传任何文档时执行检索
- **THEN** 返回空列表，不报错
