# system/error-semantics Specification

## Purpose

TBD - created by archiving change ai-production-hardening. Update Purpose after archive.

## Requirements

### Requirement: 全局 HTTP 错误语义映射

GlobalExceptionHandler SHALL 按语义映射常见框架异常：`NoResourceFoundException` → 404、`HttpMessageNotReadableException` → 400、`MissingServletRequestParameterException` → 400（携带缺失参数名，中英双语消息）、`AiUpstreamException` → 502（可读原因）、方法参数校验失败 → 400；仅真正未预期异常落 500 兜底。所有错误响应 MUST 使用统一响应结构且文案支持 `{0}` 占位参数，禁止把堆栈或内部信息直接暴露给前端。

#### Scenario: 缺少必填参数返回 400

- **WHEN** 请求 `/system/dict/data/list` 未携带必填参数 `dictType`
- **THEN** 返回 HTTP 400 与「缺少必填参数 dictType」类可读错误，MUST NOT 落入 500 兜底

#### Scenario: 请求体不可解析返回 400

- **WHEN** POST 请求的 JSON 请求体语法错误
- **THEN** 返回 HTTP 400，不落 500
