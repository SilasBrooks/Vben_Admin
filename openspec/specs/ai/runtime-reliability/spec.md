# ai/runtime-reliability Specification

## Purpose

TBD - created by archiving change ai-production-hardening. Update Purpose after archive.

## Requirements

### Requirement: AI 并发治理与虚拟线程

AI 对话与多步计划的 SSE 工作任务 SHALL 运行在虚拟线程上（应用开启 `spring.threads.virtual.enabled=true`，任务以 `Thread.ofVirtual()` 启动），MUST NOT 为每次对话创建无界的平台线程。系统 SHALL 提供全局 AI 并发上限（`Semaphore`，yml `vben.ai.max-concurrent` 可配，默认 20）：对话开始前获取许可，获取失败 MUST 立即通过 SSE `error` 事件返回可读「AI 服务繁忙，请稍后再试」类提示并结束本次请求，MUST NOT 让请求无限排队或静默丢弃；任务结束（含用户停止、超时、断连）MUST 释放许可。

#### Scenario: 并发超限繁忙提示

- **WHEN** 并发进行中的 AI 对话已达上限且新用户发起对话
- **THEN** 新请求立即收到 SSE error 事件的「繁忙」提示，正在进行的对话不受影响

#### Scenario: 任务结束释放许可

- **WHEN** 用户点击停止或连接超时导致本次对话终止
- **THEN** 并发许可被释放，后续请求可正常进入

### Requirement: Embedding 查询向量缓存

检索测试与 AI 工具 `search_knowledge` 的查询向量化 SHALL 优先读取 Redis 缓存（key 含模型名与查询文本摘要，TTL 7 天），命中时 MUST NOT 调用上游 Embedding 接口；未命中时调用上游并将结果写回缓存。缓存 MUST 仅作用于查询向量，文档块向量 MUST 仍以入库时生成的向量为准；缓存 key MUST 与配置的模型绑定（换模型自动失效）。Embedding 配置的启用/停用/切换 MUST 使旧缓存不再被新请求命中（key 前缀含模型）。

#### Scenario: 相同查询第二次命中缓存

- **WHEN** 同一模型下同一查询文本在 7 天内第二次执行检索
- **THEN** 直接返回缓存的向量，上游 Embedding 接口零调用，检索结果一致

#### Scenario: 更换模型后缓存隔离

- **WHEN** 管理员将激活 Embedding 从模型 A 切换为模型 B
- **THEN** 检索查询使用 B 的向量缓存与 B 的上游调用，A 的缓存不污染 B 的结果

### Requirement: SSE 反向代理兼容

AI 对话与多步计划的 SSE 响应 SHALL 携带 `X-Accel-Buffering: no` 与 `Cache-Control: no-cache` 响应头，MUST 保证经 nginx 等反向代理部署时流式事件不被缓冲；README 注意事项 SHALL 说明网关空闲超时 MUST 大于后端 SSE 超时。

#### Scenario: nginx 部署不缓冲

- **WHEN** 通过开启了 proxy_buffering 的 nginx 访问 AI 对话
- **THEN** 响应头 X-Accel-Buffering: no 使 nginx 对该连接禁用缓冲，前端逐段收到流式内容
