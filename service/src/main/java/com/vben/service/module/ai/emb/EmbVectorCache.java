package com.vben.service.module.ai.emb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vben.service.common.redis.RedisKeys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Embedding 查询向量 Redis 缓存：仅缓存查询向量（文档块向量不入缓存，一次性写入），
 * key 绑定实际服务的模型名（换模型/主备切换自动隔离），TTL 7 天。
 *
 * <p>Redis 读写失败不阻断检索：降级为直调上游并打日志（缓存是优化不是依赖）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmbVectorCache {

  /** 缓存有效期：7 天 */
  private static final Duration TTL = Duration.ofDays(7);

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final StringRedisTemplate redis;

  /** 读取缓存的查询向量；未命中或 Redis 异常返回 null（调用方直调上游） */
  public float[] get(String model, String text) {
    try {
      String value = redis.opsForValue().get(RedisKeys.embeddingVectorCache(model, sha256Hex(text)));
      if (value == null || value.isBlank()) {
        return null;
      }
      JsonNode arr = MAPPER.readTree(value);
      if (!arr.isArray() || arr.isEmpty()) {
        return null;
      }
      float[] vector = new float[arr.size()];
      for (int i = 0; i < arr.size(); i++) {
        vector[i] = (float) arr.get(i).asDouble();
      }
      return vector;
    } catch (Exception e) {
      log.warn("Embedding 查询缓存读取失败，降级直调上游: {}", e.getMessage());
      return null;
    }
  }

  /** 写入查询向量缓存；Redis 异常仅打日志，不影响检索结果 */
  public void put(String model, String text, float[] vector) {
    try {
      redis.opsForValue().set(RedisKeys.embeddingVectorCache(model, sha256Hex(text)),
          MAPPER.writeValueAsString(vector), TTL);
    } catch (Exception e) {
      log.warn("Embedding 查询缓存写入失败: {}", e.getMessage());
    }
  }

  /** 查询文本 SHA-256（hex 小写）：文本可能超长，摘要做 key */
  static String sha256Hex(String text) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(digest.length * 2);
      for (byte b : digest) {
        sb.append(Character.forDigit((b >> 4) & 0xF, 16))
            .append(Character.forDigit((b & 0xF), 16));
      }
      return sb.toString();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", e);
    }
  }
}
