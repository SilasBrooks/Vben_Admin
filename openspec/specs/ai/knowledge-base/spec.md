# ai/knowledge-base Specification

## Purpose
提供知识库 MVP 能力：管理员上传 md/txt 文档，系统切块并向量化存入 pgvector，对外提供 Top-K 相似片段检索。是 AI 助手 RAG 问答的知识底座，也可独立用于检索测试。

## Requirements

### Requirement: 文档上传与格式校验

系统 SHALL 提供知识库文档单请求上传接口（Kb:Doc:Upload，幂等 + 限流）：仅接受 `.md`/`.txt`/`.pdf`/`.docx` 扩展名，单请求路径大小上限 10MB。非白名单扩展名或超限 MUST 返回可读业务错误。文档元信息（原始文件名、大小、上传人、时间）SHALL 落库；≤10MB 的 md/txt 文档正文 MUST 从上传内容直接读取入库（兼容存量语义），pdf/docx 与分片上传的文档正文 MUST 存对象存储并记录存储键。同名文件 MUST 允许重复上传（各自独立处理）。系统 SHALL 另提供大文件分片上传路径（见「大文件分片上传」需求），上限 200MB；前端 SHALL 按文件大小自动选路。

#### Scenario: 非法扩展名拒绝
- **WHEN** 用户上传 `manual.exe`
- **THEN** 返回「仅支持 md/txt/pdf/docx 文档」类业务错误，不产生任何数据

#### Scenario: 合法文档受理
- **WHEN** 用户单请求上传 200KB 的 `接入指南.md`
- **THEN** 文档记录创建且初始状态为「处理中」，接口立即返回文档 id，正文直接入库，不阻塞等待向量化完成

#### Scenario: 未激活嵌入模型时上传
- **WHEN** 系统无激活的 Embedding 配置时上传文档（任一路径）
- **THEN** 返回「请先在系统管理-嵌入配置中添加并激活模型」类可读错误，不产生文档记录

#### Scenario: pdf 受理
- **WHEN** 用户上传 8MB 的文字型 `产品手册.pdf`
- **THEN** 文档记录创建、正文转存对象存储并记录存储键，初始状态为「处理中」，接口立即返回

### Requirement: 切块与异步向量化

系统 SHALL 在文档受理后异步执行处理管线，并 SHALL 记录阶段（PARSING/CHUNKING/EMBEDDING）与进度百分比（0-100，列表可见）：① 解析——md/txt 直接解码文本；pdf 经 PDFBox 按页流式提取文本；docx 经 POI 按段落提取文本；解析结果为空（如扫描版 PDF 无文本层）MUST 置为失败并给出可读原因；② 切块——Markdown 按标题层级（`#`/`##`/`###`）优先切分，超过单块上限时按段落与长度窗口二次切分；纯文本与提取文本按长度窗口切分；相邻块 SHALL 保留少量重叠字符以保上下文连续；单文档块总量超过配额（默认 20000 块）MUST 置为失败并提示拆分文档；③ 批量向量化——按激活的 Embedding 配置逐批调用并入库，每批完成 MUST 持久化已处理块数作为断点。处理状态 MUST 在「处理中/完成/失败」间流转，失败 MUST 记录可读原因并在列表可见；处理中 MUST 拒绝重复触发与删除；失败文档 SHALL 支持「重试」，重试 MUST 从断点（已入库块之后）续跑而非从头开始。服务重启时处于「处理中」的文档 MUST 置为失败（原因注明服务重启），重试后从断点续跑。未配置或未激活 Embedding 模型时上传 MUST 明确报错提示先配置。

#### Scenario: Markdown 按标题切块
- **WHEN** 上传含 3 个二级标题的说明文档
- **THEN** 生成至少 3 个语义块，各块独立向量化入库

#### Scenario: PDF 按页流式解析
- **WHEN** 上传 120 页文字型 PDF
- **THEN** 解析阶段按页流式提取文本（内存占用与页数无关），切块向量化完成后状态「完成」

#### Scenario: 扫描版 PDF 报错
- **WHEN** 上传无文本层的扫描版 PDF
- **THEN** 文档状态「失败」，原因为「未识别到文本内容（可能是扫描件）」，不产生任何向量块

#### Scenario: 进度可见
- **WHEN** 500 块的文档向量化进行到 250 块
- **THEN** 列表该行显示 EMBEDDING 阶段与约 50% 进度

#### Scenario: 失败断点续跑
- **WHEN** 向量化第 250 批时上游 API 连续超时致文档失败，用户点击重试
- **THEN** 处理从已入库块之后继续，已完成块不重复调用向量化

#### Scenario: 重启恢复
- **WHEN** 服务在向量化中途重启
- **THEN** 该文档状态「失败」且原因注明服务重启；点击重试从断点续跑

#### Scenario: 处理失败可见
- **WHEN** 向量化过程中上游 API 返回 401
- **THEN** 该文档状态变为「失败」，错误原因可读展示，已入库的部分块不产生检索污染（文档整体不可检索）

#### Scenario: 块数配额保护
- **WHEN** 单文档切块超过配额上限
- **THEN** 文档状态「失败」，提示文档过大请拆分，不继续向量化

#### Scenario: 未配置嵌入模型
- **WHEN** 系统无激活的 Embedding 配置时上传文档
- **THEN** 返回「请先在系统管理-嵌入配置中添加并激活模型」类可读错误

### Requirement: 文档列表与删除

系统 SHALL 提供文档分页列表（Kb:Doc:List）：文件名模糊过滤，展示文件名、大小、块数、状态、处理阶段与进度（处理中时）、错误原因、上传人、时间。删除（Kb:Doc:Delete，审计）SHALL 级联删除该文档全部向量块；文档正文关联对象存储文件时 SHALL 按引用计数递减，引用归零 MUST 清理存储文件；处理中状态 MUST 拒绝删除。

#### Scenario: 删除级联清理
- **WHEN** 用户删除一个已完成向量化、含 42 个块的独立文档
- **THEN** 文档记录与 42 个向量块全部移除，关联存储文件清理，检索结果中不再出现该文档内容

#### Scenario: 秒传共享文件删除不误删
- **WHEN** 两个文档经秒传引用同一存储文件，删除其中一个
- **THEN** 另一文档内容与检索不受影响，存储文件保留（引用计数未归零）

#### Scenario: 处理中禁删
- **WHEN** 删除处于「处理中」的文档
- **THEN** 返回业务错误，数据保留

### Requirement: 前端知识库页面

前端 SHALL 在「AI 平台」目录下提供知识库页面（`/system/kb`）：文档列表（useVbenVxeGrid，状态列带处理中/完成/失败标识，失败可查看原因）+ 上传（ElUpload 托管 http-request 自定义上传，限 md/txt，处理中禁重复上传）+ 删除（二次确认）+ 「检索测试」弹窗（输入问题、展示命中片段、匹配通道标签与融合得分），按钮以 Kb:Doc:Upload/Delete/List 权限码控制。

#### Scenario: 上传后状态轮转

- **WHEN** 用户上传文档后刷新列表
- **THEN** 该行状态从「处理中」随后台完成变为「完成」，块数回填

#### Scenario: 检索测试

- **WHEN** 用户在检索测试弹窗输入问题并提交
- **THEN** 弹窗展示命中片段列表（文档名、内容摘要、匹配通道标签、融合得分），空结果时提示无命中

### Requirement: 大文件分片上传

系统 SHALL 提供知识库文档分片上传协议（Kb:Doc:Upload 权限，限流），单文件上限 200MB，支持白名单内 md/txt/pdf/docx：① init——客户端提交文件名、大小、整文件 SHA-256、单片大小，服务端幂等返回 uploadId 与已收分片索引列表；若 SHA-256 命中已入库文件（秒传）SHALL 直接创建文档并返回秒传标记，不产生会话；② chunk——客户端按索引并发上传分片，服务端流式落盘至临时目录，MUST NOT 整片读入内存堆后长期持有；③ complete——服务端按索引顺序流式合并分片、校验合并后整文件 SHA-256（不匹配 MUST 失败并清理会话），经 StorageService 存储并创建文档进入处理管线；④ abort——放弃上传并清理临时分片与会话。上传会话 MUST 有过期时间（默认 24 小时），过期会话与残留分片 SHALL 被清理；同一用户进行中的分片会话数 SHALL 有上限。分片上传创建的文档与单请求路径产物语义一致（创建后进入异步处理管线）。

#### Scenario: 大文件分片上传成功
- **WHEN** 客户端对 150MB 的 `部署手册.pdf` 完成 init → 全部分片 → complete
- **THEN** 合并后哈希校验通过，文档创建并进入处理管线，临时分片清理

#### Scenario: 断点续传
- **WHEN** 100 个分片已传 60 个后客户端中断，重新 init（同名同大小同哈希）
- **THEN** 返回同一 uploadId 与已收分片列表，客户端续传剩余 40 片后 complete 成功

#### Scenario: 秒传
- **WHEN** init 提交的 SHA-256 与库中已有文件一致
- **THEN** 直接创建关联同一存储文件的新文档并返回秒传标记，客户端无需上传任何分片

#### Scenario: 哈希不匹配拒绝
- **WHEN** complete 时合并后整文件 SHA-256 与 init 声明不一致
- **THEN** 返回可读错误，会话与临时分片清理，不产生文档记录

#### Scenario: 过期会话清理
- **WHEN** 分片会话超过过期时间未 complete
- **THEN** 会话与残留分片被定时清理，不产生文档记录

### Requirement: 前端分片上传与进度交互

前端知识库页面 SHALL 按文件大小自动选路：≤10MB 走原单请求上传；>10MB 计算 SHA-256 后走分片协议（并发上传、单片失败自动重试、整体可中断续传），秒传命中 SHALL 提示零上传完成。列表处理中文档 SHALL 轮询刷新阶段与进度，失败行 SHALL 提供「重试」按钮（确认后触发重试）。

#### Scenario: 大文件自动走分片
- **WHEN** 用户选择 60MB 的 pdf 上传
- **THEN** 前端切片并发上传并展示上传进度，完成后列表出现处理中文档

#### Scenario: 处理中进度轮询
- **WHEN** 列表存在处理中文档
- **THEN** 页面定时刷新，该行进度百分比随后台推进增长直至完成或失败

### Requirement: 全文索引与中文分词

系统 SHALL 为知识库块（kb_chunk）维护全文检索索引：块入库（切块阶段）时由应用侧分词器生成分词结果并写入 `content_tsv` tsvector 列，列上 MUST 建立 GIN 索引。分词器 MUST 不依赖任何数据库扩展：中文文本按相邻两字（bigram）切分，英文与数字序列按词切分，全部 token 以空格连接后经 `to_tsvector('simple', ...)` 入库。存量块的分词索引 SHALL 由应用启动时批量回填（幂等：仅处理 `content_tsv IS NULL` 的行，分批执行），回填失败 MUST NOT 阻塞服务启动。检索查询文本 MUST 经同一分词器处理后再参与全文匹配。

#### Scenario: 中文块建立全文索引

- **WHEN** 上传含「系统接入指南」正文的文档并完成向量化
- **THEN** 各块的 content_tsv 非空且包含 bigram 切分 token（如「接入 入系 系统 …」），GIN 索引生效

#### Scenario: 存量数据自动回填

- **WHEN** 对已有块的存量库执行本次升级并重启服务
- **THEN** 应用启动回填后全部块的 content_tsv 均非空，混合检索的全文通道对存量文档生效

#### Scenario: 分词不依赖扩展

- **WHEN** 在未安装任何中文分词扩展的 PostgreSQL 上执行初始化 SQL
- **THEN** 表结构创建成功，分词由应用侧完成，数据库仅执行 to_tsvector('simple', ...)

### Requirement: 知识检索工具结果含文档定位

`search_knowledge` 工具回喂模型的 JSON 与溯源卡片下发数据 SHALL 在每条片段中包含文档 id（docId），供前端溯源卡片跳转文档原文预览使用；docId MUST 与检索命中的真实文档一致。

#### Scenario: 片段携带文档 id

- **WHEN** search_knowledge 检索命中返回 snippets
- **THEN** 每条 snippet 含 docId 字段且与命中文档一致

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
