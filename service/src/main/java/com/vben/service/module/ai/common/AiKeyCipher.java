package com.vben.service.module.ai.common;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AI API Key 应用级加密（AES-256-GCM）。
 *
 * <p>密钥为 Base64 编码的 32 字节随机密钥，来源解析见 {@link DataKeyProvider}：
 * 显式配置（环境变量 {@code VBEN_DATA_KEY}）优先，未设置时复用/自动生成本地密钥文件
 * {@code ~/.vben/data-key}（docker profile 缺省保持 fail-fast）。由 {@link AiKeyConfig} 装配。
 * 密文格式 {@code enc:base64(iv||ciphertext+tag)}，iv 每次随机（12 字节）。
 * 密钥 MUST NOT 进 git；日志不得打印 Key 原文或密文。
 */
public class AiKeyCipher {

  /** 密文前缀：迁移幂等判断与读写路径识别 */
  public static final String PREFIX = "enc:";

  private static final String TRANSFORM = "AES/GCM/NoPadding";
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKey key;
  private final SecureRandom random = new SecureRandom();

  public AiKeyCipher(String dataKey) {
    if (dataKey == null || dataKey.isBlank()) {
      throw new IllegalStateException(
          "数据加密密钥未配置：请设置环境变量 VBEN_DATA_KEY（Base64 编码的 32 字节随机密钥，"
              + "可用 openssl rand -base64 32 生成）后启动；密钥务必安全备份，丢失后库中已加密的 API Key 将无法解密");
    }
    byte[] raw;
    try {
      raw = Base64.getDecoder().decode(dataKey.trim());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("vben.security.data-key 不是合法的 Base64 密钥", e);
    }
    if (raw.length != 32) {
      throw new IllegalStateException(
          "vben.security.data-key 必须解码为 32 字节（AES-256），当前为 " + raw.length + " 字节");
    }
    this.key = new SecretKeySpec(raw, "AES");
  }

  /** 是否为 enc: 密文 */
  public static boolean isEncrypted(String value) {
    return value != null && value.startsWith(PREFIX);
  }

  /** 加密为 enc: 密文；空值与已加密值原样返回（存量迁移幂等） */
  public String encrypt(String plain) {
    if (plain == null || plain.isBlank() || isEncrypted(plain)) {
      return plain;
    }
    try {
      byte[] iv = new byte[IV_BYTES];
      random.nextBytes(iv);
      Cipher cipher = Cipher.getInstance(TRANSFORM);
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
      byte[] out = new byte[iv.length + encrypted.length];
      System.arraycopy(iv, 0, out, 0, iv.length);
      System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
      return PREFIX + Base64.getEncoder().encodeToString(out);
    } catch (Exception e) {
      throw new IllegalStateException("API Key 加密失败", e);
    }
  }

  /** 解密；未加密值（存量明文/空值）原样返回，读写路径透明兼容迁移前后两种形态 */
  public String decrypt(String stored) {
    if (stored == null || !isEncrypted(stored)) {
      return stored;
    }
    try {
      byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
      Cipher cipher = Cipher.getInstance(TRANSFORM);
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
      byte[] plain = cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES);
      return new String(plain, StandardCharsets.UTF_8);
    } catch (Exception e) {
      throw new IllegalStateException(
          "API Key 解密失败：请检查数据加密密钥（VBEN_DATA_KEY）是否与加密时一致", e);
    }
  }
}
