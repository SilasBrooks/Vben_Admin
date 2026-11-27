package com.vben.service.module.ai.emb;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.vben.service.common.BizException;
import com.vben.service.module.ai.common.AiKeyCipher;
import com.vben.service.module.ai.emb.mapper.SysEmbeddingConfigMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 激活 Embedding 解析器：知识库向量化/检索与具体配置解耦的唯一入口。
 *
 * <p>与对话模型不同，Embedding 无 yml 兜底（不同厂商协议差异大且非必需能力）：
 * 未配置或未激活时抛出可读业务错误，由调用方决定提示方式。
 *
 * <p>主备链语义：主配置 = {@code is_active=1 AND enabled=1}；
 * 备选链 = 其余 {@code enabled=1} 的配置按创建时间/ID 升序。
 * 主配置调用失败（连接/认证/5xx）时由调用方按链顺序切换备选各重试一次。
 */
@Component
@RequiredArgsConstructor
public class ActiveEmbeddingResolver {

  private final SysEmbeddingConfigMapper mapper;
  private final AiKeyCipher cipher;

  /** 解析主备链（主在前，备按创建序），Key 解密为原文供调用；未配置/未激活时抛出引导配置的可读错误 */
  public List<EmbEndpoint> requireChain() {
    List<EmbEndpoint> chain = new ArrayList<>();
    SysEmbeddingConfig primary = mapper.selectOne(new QueryWrapper<SysEmbeddingConfig>()
        .eq("is_active", 1)
        .eq("enabled", 1)
        .last("LIMIT 1"));
    if (primary != null) {
      primary.setApiKey(cipher.decrypt(primary.getApiKey()));
      chain.add(EmbEndpoint.from(primary));
    }
    QueryWrapper<SysEmbeddingConfig> q = new QueryWrapper<SysEmbeddingConfig>().eq("enabled", 1);
    if (primary != null) {
      q.ne("id", primary.getId());
    }
    q.orderByAsc("create_time").orderByAsc("id");
    for (SysEmbeddingConfig cfg : mapper.selectList(q)) {
      cfg.setApiKey(cipher.decrypt(cfg.getApiKey()));
      chain.add(EmbEndpoint.from(cfg));
    }
    if (chain.isEmpty()) {
      throw BizException.badRequest("error.ai.emb.notActive");
    }
    return chain;
  }
}
