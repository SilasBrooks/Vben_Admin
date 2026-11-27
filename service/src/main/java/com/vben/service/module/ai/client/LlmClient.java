package com.vben.service.module.ai.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vben.service.module.ai.llm.ActiveLlmResolver;
import com.vben.service.module.ai.llm.LlmEndpoint;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * LLM 流式对话客户端（OpenAI 兼容协议 /v1/chat/completions）。
 *
 * <p>使用 JDK 内置 HttpClient，零新增依赖；端点由 {@link ActiveLlmResolver}
 * 在每轮对话开始时解析为主备链（主=激活配置，备=其余启用配置），Key 只在本类随请求头发送。
 * SSE 分片在此层解析并聚合：content 逐字回调，tool_calls 按 index 拼齐
 * arguments 分片后整体回调，上层不感知流式分片细节。
 */
@Slf4j
@Component
public class LlmClient {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final String SSE_DATA_PREFIX = "data:";
  private static final String SSE_DONE = "[DONE]";

  private final ActiveLlmResolver resolver;
  private final HttpClient httpClient;

  public LlmClient(ActiveLlmResolver resolver) {
    this.resolver = resolver;
    this.httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();
  }

  /** 上游请求体（tools/temperature/max_tokens/stream_options 为空时不下发该字段） */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  private record ChatRequest(String model, List<DeepMessage> messages,
                             Boolean stream, List<Map<String, Object>> tools,
                             java.math.BigDecimal temperature, Integer maxTokens,
                             @JsonProperty("stream_options") Map<String, Object> streamOptions) {
  }

  /** 连通性测试结果 */
  public record PingResult(String model, long elapsedMs, String reply) {
  }

  /**
   * 发起一轮流式对话（端点整轮固定：多轮工具调用不中途换模型）。
   *
   * <p>主备链：按 {@link ActiveLlmResolver#resolveChain()} 顺序尝试，仅连接失败/
   * 认证失败/上游 5xx 切换下一个备选各重试一次；一旦某配置连接成功（进入流解析），
   * 本次调用固定使用该端点，流内失败不再切换（避免已下发内容重复）。全部失败时
   * 抛出主配置的原始异常；不静默回退任何兜底配置。
   *
   * @param messages  完整对话历史（调用方负责维护）
   * @param tools     本轮可用工具定义（OpenAI tools schema），空列表表示纯对话
   * @param handler   文本/工具回调
   * @param cancel    取消令牌
   */
  public void streamChat(List<DeepMessage> messages, List<Map<String, Object>> tools,
                         StreamHandler handler, CancelToken cancel) {
    List<LlmEndpoint> chain = resolver.resolveChain();
    long startMs = System.currentTimeMillis();
    AiUpstreamException primaryFailure = null;
    HttpResponse<java.util.stream.Stream<String>> response = null;
    LlmEndpoint chosen = null;
    for (int i = 0; i < chain.size(); i++) {
      LlmEndpoint endpoint = chain.get(i);
      boolean last = i == chain.size() - 1;
      try {
        if (!endpoint.hasKey()) {
          throw new AiUpstreamException("AI 服务未配置 API Key，请在「系统管理-模型配置」添加并激活");
        }
        response = connect(endpoint, messages, tools, cancel);
        chosen = endpoint;
        if (i > 0) {
          log.warn("LLM 主备切换生效：本次对话改用备选配置（model={}）", endpoint.model());
        }
        break;
      } catch (AiStreamCancelledException e) {
        throw e;
      } catch (AiUpstreamException e) {
        // 业务类失败（OTHER）或已是最后一个配置：不再切换
        if (!e.isSwitchable() || last) {
          throw primaryFailure != null ? primaryFailure : e;
        }
        if (primaryFailure == null) {
          primaryFailure = e;
        }
        log.warn("LLM 主备切换：配置[{}]调用失败（{}），自动切换下一备选", endpoint.model(),
            e.getMessage());
      }
    }
    if (chosen == null || response == null) {
      // 防御兜底：resolveChain 恒非空且最后一个失败必抛，理论不可达
      throw primaryFailure != null ? primaryFailure
          : new AiUpstreamException("AI 服务暂时不可用，请稍后重试");
    }
    parseSse(response, handler, cancel, chosen.model(), startMs);
  }

  /**
   * 连接上游并完成状态码检查（主备切换判定区间：连接失败/认证失败/5xx）。
   * 一旦返回 200 响应，后续流解析失败不再参与切换。
   */
  private HttpResponse<java.util.stream.Stream<String>> connect(LlmEndpoint endpoint,
                                                                List<DeepMessage> messages,
                                                                List<Map<String, Object>> tools,
                                                                CancelToken cancel) {
    String requestBody;
    try {
      // stream_options.include_usage：要求上游在流末尾返回 usage 分片（OpenAI 兼容协议标准字段）
      requestBody = MAPPER.writeValueAsString(new ChatRequest(
          endpoint.model(), messages, Boolean.TRUE, tools,
          endpoint.temperature(), endpoint.maxTokens(), Map.of("include_usage", true)));
    } catch (Exception e) {
      throw new AiUpstreamException("AI 请求序列化失败", e);
    }

    HttpRequest request = HttpRequest.newBuilder()
        .uri(chatCompletionsUri(endpoint.baseUrl()))
        .timeout(Duration.ofSeconds(endpoint.timeoutSeconds()))
        .header("Content-Type", "application/json")
        .header("Authorization", "Bearer " + endpoint.apiKey())
        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
        .build();

    HttpResponse<java.util.stream.Stream<String>> response;
    try {
      response = httpClient.send(request, HttpResponse.BodyHandlers.ofLines());
    } catch (HttpTimeoutException e) {
      throw AiUpstreamException.connection("AI 服务响应超时，请稍后重试", e);
    } catch (Exception e) {
      if (cancel.isCancelled() || Thread.currentThread().isInterrupted()) {
        throw new AiStreamCancelledException();
      }
      throw AiUpstreamException.connection("AI 服务暂时不可用，请稍后重试", e);
    }

    if (response.statusCode() != 200) {
      String errorBody;
      try (var lines = response.body()) {
        errorBody = lines.reduce("", (a, b) -> a + b);
      }
      int status = response.statusCode();
      String message = mapHttpError(status, errorBody);
      if (status == 401 || status == 402 || status == 403) {
        throw AiUpstreamException.auth(message);
      }
      if (status >= 500) {
        throw AiUpstreamException.server(message);
      }
      throw new AiUpstreamException(message);
    }
    return response;
  }

  /**
   * 连通性测试（非流式）：stream=false + max_tokens=1 的最小补全，
   * 返回耗时与模型回复；任何失败都以 AiUpstreamException 抛出可读原因。
   */
  public PingResult ping(LlmEndpoint endpoint) {
    if (!endpoint.hasKey()) {
      throw new AiUpstreamException("该配置未填写 API Key");
    }
    String requestBody;
    try {
      requestBody = MAPPER.writeValueAsString(new ChatRequest(endpoint.model(),
          List.of(DeepMessage.user("ping")), Boolean.FALSE, null, endpoint.temperature(), 1, null));
    } catch (Exception e) {
      throw new AiUpstreamException("AI 请求序列化失败", e);
    }

    HttpRequest request = HttpRequest.newBuilder()
        .uri(chatCompletionsUri(endpoint.baseUrl()))
        .timeout(Duration.ofSeconds(Math.max(endpoint.timeoutSeconds(), 60)))
        .header("Content-Type", "application/json")
        .header("Authorization", "Bearer " + endpoint.apiKey())
        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
        .build();

    long start = System.currentTimeMillis();
    HttpResponse<String> response;
    try {
      response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (HttpTimeoutException e) {
      throw new AiUpstreamException("连接超时，请检查接口地址与网络", e);
    } catch (Exception e) {
      throw new AiUpstreamException("无法连接到接口地址，请检查地址与网络可达性", e);
    }
    long elapsed = System.currentTimeMillis() - start;

    if (response.statusCode() != 200) {
      throw new AiUpstreamException(mapHttpError(response.statusCode(), response.body()));
    }
    try {
      JsonNode root = MAPPER.readTree(response.body());
      String model = root.path("model").asText(endpoint.model());
      String reply = root.path("choices").path(0).path("message").path("content").asText("");
      return new PingResult(model, elapsed, reply);
    } catch (Exception e) {
      throw new AiUpstreamException("响应格式不符合 OpenAI 兼容协议", e);
    }
  }

  /** 逐行解析 SSE：聚合 content 与 tool_calls 分片；流结束时回调一次用量（包内可见以便单测直调） */
  void parseSse(HttpResponse<java.util.stream.Stream<String>> response,
                StreamHandler handler, CancelToken cancel,
                String model, long startMs) {
    // index -> 聚合中的工具调用
    Map<Integer, ToolCallAggregator> aggregators = new LinkedHashMap<>();
    // usage 恰回调一次：标准实现仅末尾一个分片带 usage，个别网关每片都带时只取首片
    boolean[] usageSent = {false};

    try (var lines = response.body()) {
      lines.forEach(line -> {
        if (cancel.isCancelled() || Thread.currentThread().isInterrupted()) {
          throw new AiStreamCancelledException();
        }
        if (line == null || line.isBlank() || !line.startsWith(SSE_DATA_PREFIX)) {
          return;
        }
        String payload = line.substring(SSE_DATA_PREFIX.length()).trim();
        if (SSE_DONE.equals(payload)) {
          return;
        }
        try {
          JsonNode chunk = MAPPER.readTree(payload);

          // usage 分片：stream_options.include_usage 生效时上游在流末尾返回
          // （该分片 choices 为空数组，不能走下方 choice 提前返回逻辑）
          JsonNode usageNode = chunk.path("usage");
          if (!usageSent[0] && usageNode.isObject() && usageNode.size() > 0) {
            usageSent[0] = true;
            handler.onUsage(new LlmUsage(model,
                usageNode.hasNonNull("prompt_tokens")
                    ? usageNode.get("prompt_tokens").asLong() : null,
                usageNode.hasNonNull("completion_tokens")
                    ? usageNode.get("completion_tokens").asLong() : null,
                usageNode.hasNonNull("total_tokens")
                    ? usageNode.get("total_tokens").asLong() : null,
                System.currentTimeMillis() - startMs));
          }

          JsonNode choice = chunk.path("choices").path(0);
          if (choice.isMissingNode()) {
            return;
          }
          JsonNode delta = choice.path("delta");

          // 思考内容片段（DeepSeek/GLM/Qwen 用 reasoning_content，OpenRouter 系用 reasoning）
          String reasoning = delta.path("reasoning_content").asText(null);
          if (reasoning == null || reasoning.isEmpty()) {
            reasoning = delta.path("reasoning").asText(null);
          }
          if (reasoning != null && !reasoning.isEmpty()) {
            handler.onReasoning(reasoning);
          }

          // 正文片段
          String text = delta.path("content").asText(null);
          if (text != null && !text.isEmpty()) {
            handler.onText(text);
          }

          // 工具调用分片（id/name 通常首片出现，arguments 逐片追加）
          JsonNode toolCallsNode = delta.path("tool_calls");
          if (toolCallsNode.isArray()) {
            for (JsonNode node : toolCallsNode) {
              int index = node.path("index").asInt(0);
              ToolCallAggregator agg = aggregators.computeIfAbsent(index, k -> new ToolCallAggregator());
              if (node.hasNonNull("id")) {
                agg.id = node.get("id").asText();
              }
              JsonNode fn = node.path("function");
              if (!fn.isMissingNode()) {
                if (fn.hasNonNull("name")) {
                  agg.name = fn.get("name").asText();
                }
                if (fn.hasNonNull("arguments")) {
                  agg.arguments.append(fn.get("arguments").asText());
                }
              }
            }
          }

          // 本轮以工具调用结束：拼齐后整体回调
          if ("tool_calls".equals(choice.path("finish_reason").asText(null))) {
            List<ToolCall> toolCalls = new ArrayList<>();
            for (ToolCallAggregator agg : aggregators.values()) {
              toolCalls.add(ToolCall.of(agg.id, agg.name, agg.arguments.toString()));
            }
            handler.onToolCalls(toolCalls);
          }
        } catch (AiStreamCancelledException e) {
          throw e;
        } catch (Exception e) {
          log.warn("LLM SSE 分片解析失败，已跳过: {}", payload, e);
        }
      });
      // 流正常结束仍未收到 usage 分片：tokens 记 null（调用次数保持准确，token 合计偏保守）
      if (!usageSent[0]) {
        handler.onUsage(new LlmUsage(model, null, null, null,
            System.currentTimeMillis() - startMs));
      }
    } catch (AiStreamCancelledException e) {
      throw e;
    } catch (Exception e) {
      if (cancel.isCancelled() || Thread.currentThread().isInterrupted()) {
        throw new AiStreamCancelledException();
      }
      if (e instanceof AiUpstreamException aue) {
        throw aue;
      }
      throw new AiUpstreamException("读取 AI 流式响应失败，请稍后重试", e);
    }
  }

  /** HTTP 状态码 → 中文可读提示（协议无关，不再绑定具体厂商） */
  private String mapHttpError(int status, String body) {
    log.warn("LLM 上游错误 status={} body={}", status, body);
    return switch (status) {
      case 401 -> "AI 服务 API Key 无效或已过期，请在模型配置中检查该配置的 Key";
      case 402, 403 -> "AI 服务账户余额不足或无调用权限，请检查该模型配置对应账户";
      case 404 -> "AI 模型或接口地址配置错误，请检查模型配置的 base_url 与 model";
      case 429 -> "AI 请求过于频繁，请稍后再试";
      default -> "AI 服务返回错误（HTTP " + status + "），请稍后重试";
    };
  }

  /**
   * 拼接 chat/completions 请求地址，兼容不同厂商的版本路径约定：
   *
   * <ul>
   *   <li>已带版本路径段（/v1、/api/v3、/api/paas/v4 等）→ 追加 /chat/completions
   *      （火山方舟 https://ark.cn-beijing.volces.com/api/v3、GLM、dashscope 等）
   *   <li>已写全到 /chat/completions → 原样使用
   *   <li>裸域名（如 DeepSeek 官方 https://api.deepseek.com）→ 按 OpenAI 惯例补 /v1 前缀
   * </ul>
   */
  static URI chatCompletionsUri(String baseUrl) {
    String root = baseUrl == null ? "" : baseUrl.trim();
    while (root.endsWith("/")) {
      root = root.substring(0, root.length() - 1);
    }
    if (root.endsWith("/chat/completions")) {
      return URI.create(root);
    }
    if (root.matches(".*" + "/v\\d+$")) {
      return URI.create(root + "/chat/completions");
    }
    return URI.create(root + "/v1/chat/completions");
  }

  /** 工具调用分片聚合器 */
  private static class ToolCallAggregator {
    private String id;
    private String name;
    private final StringBuilder arguments = new StringBuilder();
  }
}
