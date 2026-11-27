package com.vben.service.bootstrap;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.vben.service.module.ai.common.AiKeyCipher;
import com.vben.service.module.ai.emb.SysEmbeddingConfig;
import com.vben.service.module.ai.emb.mapper.SysEmbeddingConfigMapper;
import com.vben.service.module.ai.llm.SysLlmConfig;
import com.vben.service.module.ai.llm.mapper.SysLlmConfigMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 存量 API Key 明文迁移：启动时扫描 sys_llm_config / sys_embedding_config，
 * 非 {@code enc:} 前缀且非空值逐行加密回写（幂等，可重复执行），日志输出迁移行数。
 *
 * <p>前提：数据加密密钥已就绪——{@link AiKeyCipher} 由
 * {@link com.vben.service.module.ai.common.DataKeyProvider} 解析
 * （显式配置 > 本地密钥文件 > 自动生成；docker profile 缺省 fail-fast），
 * 解析失败时应用启动已在 bean 装配阶段失败，本 Runner 不会执行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiKeyMigrator implements ApplicationRunner {

  private final AiKeyCipher cipher;
  private final SysLlmConfigMapper llmMapper;
  private final SysEmbeddingConfigMapper embMapper;

  @Override
  public void run(ApplicationArguments args) {
    int llmCount = migrateLlm();
    int embCount = migrateEmb();
    if (llmCount + embCount > 0) {
      log.info("存量 API Key 加密迁移完成：模型配置 {} 行，嵌入配置 {} 行", llmCount, embCount);
    } else {
      log.info("存量 API Key 加密迁移：无待迁移明文 Key");
    }
  }

  private int migrateLlm() {
    List<SysLlmConfig> rows = llmMapper.selectList(new QueryWrapper<SysLlmConfig>().isNotNull("api_key"));
    int count = 0;
    for (SysLlmConfig cfg : rows) {
      String key = cfg.getApiKey();
      if (key == null || key.isBlank() || AiKeyCipher.isEncrypted(key)) {
        continue;
      }
      log.info("API Key 迁移：模型配置 [{}]（id={}）明文 Key 将加密入库", cfg.getName(), cfg.getId());
      cfg.setApiKey(cipher.encrypt(key));
      llmMapper.updateById(cfg);
      count++;
    }
    return count;
  }

  private int migrateEmb() {
    List<SysEmbeddingConfig> rows =
        embMapper.selectList(new QueryWrapper<SysEmbeddingConfig>().isNotNull("api_key"));
    int count = 0;
    for (SysEmbeddingConfig cfg : rows) {
      String key = cfg.getApiKey();
      if (key == null || key.isBlank() || AiKeyCipher.isEncrypted(key)) {
        continue;
      }
      log.info("API Key 迁移：嵌入配置 [{}]（id={}）明文 Key 将加密入库", cfg.getName(), cfg.getId());
      cfg.setApiKey(cipher.encrypt(key));
      embMapper.updateById(cfg);
      count++;
    }
    return count;
  }
}
