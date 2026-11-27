package com.vben.service.module.ai.common;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 数据加密密钥（AES-256）来源解析，按优先级：
 * <ol>
 *   <li>显式配置：yml {@code vben.security.data-key}（环境变量 {@code VBEN_DATA_KEY} 注入）非空时直接使用——
 *       存量用户与 docker 部署行为不变；</li>
 *   <li>本地密钥文件：用户主目录 {@code ~/.vben/data-key} 存在时复用（跨重启/重新 clone 稳定，
 *       与机器级 dev 容器 vben5 同生命周期）；</li>
 *   <li>自动生成：两者皆无时首次启动用 SecureRandom 生成 32 字节 Base64 密钥并写盘——
 *       新 clone 零配置开箱即跑，无需 openssl。</li>
 * </ol>
 *
 * <p>docker 运行 profile 未显式配置时保持 fail-fast：容器内文件不持久（volume 仅挂载 files/），
 * 静默生成会在容器重建后换钥导致已加密 API Key 全部不可解，比 fail-fast 更危险。
 * 密钥值与密钥文件 MUST NOT 进 git；密钥丢失后库中已加密 Key 需重新录入。
 */
@Slf4j
@Component
public class DataKeyProvider {

  static final String DOCKER_PROFILE = "docker";

  private final String configuredKey;
  private final String[] activeProfiles;
  private final Path keyFile;
  private final SecureRandom random = new SecureRandom();

  /** 双构造器场景必须显式指定装配入口，否则 Spring 回退默认构造器报 No default constructor found */
  @Autowired
  public DataKeyProvider(
      @Value("${vben.security.data-key:}") String configuredKey,
      @Value("${spring.profiles.active:}") String activeProfiles) {
    this(configuredKey, activeProfiles.split(","), Path.of(System.getProperty("user.home"), ".vben", "data-key"));
  }

  /** 测试构造器：注入密钥文件路径与 profile，隔离用户真实主目录 */
  DataKeyProvider(String configuredKey, String[] activeProfiles, Path keyFile) {
    this.configuredKey = configuredKey;
    this.activeProfiles = activeProfiles;
    this.keyFile = keyFile;
  }

  /** 解析生效密钥（Base64 32 字节）；合法性校验由 {@link AiKeyCipher} 构造兜底 */
  public String provide() {
    if (configuredKey != null && !configuredKey.isBlank()) {
      log.info("数据加密密钥来源：显式配置（环境变量 VBEN_DATA_KEY）");
      return configuredKey.trim();
    }
    if (Arrays.asList(activeProfiles).contains(DOCKER_PROFILE)) {
      throw new IllegalStateException(
          "数据加密密钥未配置：docker 部署必须设置环境变量 VBEN_DATA_KEY（Base64 编码的 32 字节随机密钥，"
              + "可用 openssl rand -base64 32 生成）；容器内不自动生成——密钥文件不持久，"
              + "容器重建后库中已加密的 API Key 将无法解密");
    }
    if (Files.exists(keyFile)) {
      return readStored();
    }
    return generate();
  }

  /** 复用本地密钥文件；内容损坏时报含路径与恢复指引的可读错误，避免落到通用文案让用户摸不着头脑 */
  private String readStored() {
    String stored;
    try {
      stored = Files.readString(keyFile).trim();
    } catch (Exception e) {
      throw new IllegalStateException("本地密钥文件读取失败：" + keyFile, e);
    }
    if (stored.isEmpty() || !isValidKey(stored)) {
      throw new IllegalStateException(
          "本地密钥文件非法（需为 Base64 编码的 32 字节密钥）："
              + keyFile + "，可删除该文件后重启自动重新生成（库中已加密的 API Key 需重新录入）");
    }
    log.info("数据加密密钥来源：本地密钥文件 {}（未设置 VBEN_DATA_KEY 时自动复用）", keyFile);
    return stored;
  }

  /** Base64 解码且恰为 32 字节（AES-256）才视为合法密钥 */
  private boolean isValidKey(String base64) {
    try {
      return Base64.getDecoder().decode(base64).length == 32;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  /** 首次启动自动生成并持久化；日志明确文件路径、勿删与丢失后果 */
  private String generate() {
    try {
      byte[] raw = new byte[32];
      random.nextBytes(raw);
      String generated = Base64.getEncoder().encodeToString(raw);
      Files.createDirectories(keyFile.getParent());
      Files.writeString(keyFile, generated);
      log.info(
          "未配置 VBEN_DATA_KEY，已自动生成本地数据加密密钥文件 {}（请勿删除该文件；"
              + "丢失后库中已加密的 API Key 将无法解密，需重新录入）",
          keyFile);
      return generated;
    } catch (Exception e) {
      throw new IllegalStateException("本地密钥文件写入失败：" + keyFile, e);
    }
  }
}
