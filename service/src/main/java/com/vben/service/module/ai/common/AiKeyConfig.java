package com.vben.service.module.ai.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AiKeyCipher 装配：密钥字符串经 {@link DataKeyProvider} 解析
 * （显式配置 > 本地密钥文件 > 自动生成）后再进构造器；
 * 构造签名保持纯字符串，便于单测直构（AiKeyCipherTest 等）。
 */
@Configuration
public class AiKeyConfig {

  @Bean
  public AiKeyCipher aiKeyCipher(DataKeyProvider dataKeyProvider) {
    return new AiKeyCipher(dataKeyProvider.provide());
  }
}
