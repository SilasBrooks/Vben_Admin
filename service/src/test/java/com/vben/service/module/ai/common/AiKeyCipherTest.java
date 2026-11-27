package com.vben.service.module.ai.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * API Key AES-GCM 加解密组件单测：往返一致、enc: 前缀、空值/已加密值幂等、
 * 非法密钥 fail-fast、错误密钥解密报可读错误。
 */
class AiKeyCipherTest {

  private static final String KEY_BASE64 = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

  private AiKeyCipher cipher() {
    return new AiKeyCipher(KEY_BASE64);
  }

  @Test
  void encryptDecryptRoundTrip() {
    AiKeyCipher cipher = cipher();
    String encrypted = cipher.encrypt("sk-test-123456");
    assertThat(encrypted).startsWith("enc:").isNotEqualTo("sk-test-123456");
    assertThat(cipher.decrypt(encrypted)).isEqualTo("sk-test-123456");
  }

  @Test
  void sameInputYieldsDifferentCiphertext() {
    // GCM iv 随机：相同明文两次加密密文不同（语义安全），均可解回
    AiKeyCipher cipher = cipher();
    String a = cipher.encrypt("sk-same");
    String b = cipher.encrypt("sk-same");
    assertThat(a).isNotEqualTo(b);
    assertThat(cipher.decrypt(a)).isEqualTo("sk-same");
    assertThat(cipher.decrypt(b)).isEqualTo("sk-same");
  }

  @Test
  void blankAndAlreadyEncryptedPassThrough() {
    AiKeyCipher cipher = cipher();
    assertThat(cipher.encrypt("")).isEmpty();
    assertThat(cipher.encrypt(null)).isNull();
    String once = cipher.encrypt("sk-x");
    assertThat(cipher.encrypt(once)).isEqualTo(once); // 幂等（存量迁移可重跑）
    assertThat(cipher.decrypt("sk-plain")).isEqualTo("sk-plain"); // 存量明文透明
    assertThat(cipher.decrypt("")).isEmpty();
  }

  @Test
  void missingKeyFailsFastWithReadableError() {
    assertThatThrownBy(() -> new AiKeyCipher(""))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("VBEN_DATA_KEY");
  }

  @Test
  void shortKeyRejected() {
    String shortKey = java.util.Base64.getEncoder().encodeToString(new byte[16]);
    assertThatThrownBy(() -> new AiKeyCipher(shortKey))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("32 字节");
  }

  @Test
  void wrongKeyDecryptFailsWithReadableError() {
    AiKeyCipher other = new AiKeyCipher(
        java.util.Base64.getEncoder().encodeToString(new byte[32]));
    String encrypted = cipher().encrypt("sk-secret");
    assertThatThrownBy(() -> other.decrypt(encrypted))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("VBEN_DATA_KEY");
  }
}
