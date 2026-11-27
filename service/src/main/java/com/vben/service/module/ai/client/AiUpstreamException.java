package com.vben.service.module.ai.client;

/**
 * 上游大模型调用异常，message 始终为可直接展示给用户的中文提示。
 *
 * <p>附带错误类别 {@link Kind}：仅连接类/认证类/上游 5xx 允许主备切换，
 * 配置错误等业务类失败（OTHER）立即抛出，避免对确定性问题做无效重试。
 */
public class AiUpstreamException extends RuntimeException {

  /** 错误类别（决定主备切换策略） */
  public enum Kind {
    /** 连接类：无法连接/超时 */
    CONNECTION,
    /** 认证类：API Key 无效、余额不足、无调用权限（401/402/403） */
    AUTH,
    /** 上游服务端错误（5xx） */
    SERVER,
    /** 其他：配置错误（404/协议不符/响应解析失败等），不参与主备切换 */
    OTHER
  }

  private final Kind kind;

  public AiUpstreamException(String message) {
    this(message, Kind.OTHER, null);
  }

  public AiUpstreamException(String message, Throwable cause) {
    this(message, Kind.OTHER, cause);
  }

  private AiUpstreamException(String message, Kind kind, Throwable cause) {
    super(message, cause);
    this.kind = kind;
  }

  /** 连接类失败：允许切换备选配置 */
  public static AiUpstreamException connection(String message, Throwable cause) {
    return new AiUpstreamException(message, Kind.CONNECTION, cause);
  }

  /** 认证类失败：允许切换备选配置 */
  public static AiUpstreamException auth(String message) {
    return new AiUpstreamException(message, Kind.AUTH, null);
  }

  /** 上游 5xx：允许切换备选配置 */
  public static AiUpstreamException server(String message) {
    return new AiUpstreamException(message, Kind.SERVER, null);
  }

  /** 是否允许主备切换（连接/认证/5xx） */
  public boolean isSwitchable() {
    return kind != Kind.OTHER;
  }
}
