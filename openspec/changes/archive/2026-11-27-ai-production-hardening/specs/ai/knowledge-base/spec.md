# ai/knowledge-base Delta

## MODIFIED Requirements

### Requirement: 混合检索与 RRF 融合排序

系统 SHALL 提供混合检索接口（Kb:Doc:List）：查询文本并行两路召回——向量通道经激活的 Embedding 配置向量化后按 pgvector 余弦距离取 Top-K；全文通道经应用侧分词后按 tsvector GIN 索引取 Top-K（仅命中完成状态文档）。两路结果 SHALL 按 RRF（Reciprocal Rank Fusion）融合排序，每条 SHALL 包含文档名、文档 id、块序号、正文、融合得分 rrfScore、向量相似度 vecScore（=1-余弦距离）与匹配通道 matchType（vector 仅向量命中 / fts 仅全文命中 / both 双通道命中）。查询向量 SHALL 优先读取 Redis 缓存（规则见 ai/runtime-reliability）。检索 SHALL 固定返回 RRF 融合分降序的 Top-K，MUST NOT 引入任何第二阶段重排层（召回宽度即最终 Top-K）。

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

#### Scenario: 重复查询命中向量缓存

- **WHEN** 同一模型下同一查询文本第二次执行检索
- **THEN** 直接使用缓存向量完成检索，上游 Embedding 接口零调用
