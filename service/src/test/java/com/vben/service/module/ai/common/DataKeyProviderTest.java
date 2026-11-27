package com.vben.service.module.ai.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 数据加密密钥来源解析单测：显式配置优先、本地文件生成与跨调用复用、
 * 内容损坏可读报错、docker profile 缺省 fail-fast（密钥文件用 @TempDir 隔离）。
 */
class DataKeyProviderTest {

  private static final String KEY_BASE64 = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

  @TempDir
  Path tempDir;

  private DataKeyProvider provider(String configuredKey, String profiles) {
    return new DataKeyProvider(configuredKey, profiles.split(","), tempDir.resolve("data-key"));
  }

  @Test
  void explicitConfigWinsEvenIfFileExists() {
    Path keyFile = tempDir.resolve("data-key");
    provider("", "dev").provide(); // 先生成文件
    assertThat(Files.exists(keyFile)).isTrue();

    String resolved = provider(" " + KEY_BASE64 + " ", "dev").provide();
    assertThat(resolved).isEqualTo(KEY_BASE64); // 显式配置优先且去首尾空白
    assertThat(resolved).isNotEqualTo(readFile(keyFile)); // 生效的是显式值而非文件内容
  }

  @Test
  void generates32ByteKeyAndPersists() {
    Path keyFile = tempDir.resolve("data-key");
    String first = provider("", "dev").provide();
    assertThat(Base64.getDecoder().decode(first)).hasSize(32);
    assertThat(Files.exists(keyFile)).isTrue();

    String second = provider("", "dev").provide(); // 跨调用复用同一文件，不重新生成
    assertThat(second).isEqualTo(first);
  }

  @Test
  void reusesExistingValidFile() throws Exception {
    Path keyFile = tempDir.resolve("data-key");
    Files.writeString(keyFile, KEY_BASE64 + "\n"); // 带换行/空白的存量文件
    assertThat(provider("", "dev").provide()).isEqualTo(KEY_BASE64);
  }

  @Test
  void corruptedFileFailsWithReadableError() throws Exception {
    Path keyFile = tempDir.resolve("data-key");
    Files.writeString(keyFile, "not-a-valid-key");
    assertThatThrownBy(() -> provider("", "dev").provide())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(keyFile.toString())
        .hasMessageContaining("重新生成");
  }

  @Test
  void dockerProfileFailsFastWithoutExplicitConfig() {
    assertThatThrownBy(() -> provider("", "docker").provide())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("VBEN_DATA_KEY");
    assertThat(Files.exists(tempDir.resolve("data-key"))).isFalse(); // 不落盘
  }

  @Test
  void dockerProfileUsesExplicitConfigWhenPresent() {
    assertThat(provider(KEY_BASE64, "docker").provide()).isEqualTo(KEY_BASE64);
  }

  private String readFile(Path path) {
    try {
      return Files.readString(path);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
