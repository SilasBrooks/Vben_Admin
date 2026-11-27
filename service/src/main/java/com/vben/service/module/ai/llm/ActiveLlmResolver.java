package com.vben.service.module.ai.llm;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.vben.service.module.ai.common.AiKeyCipher;
import com.vben.service.module.ai.config.AiProperties;
import com.vben.service.module.ai.llm.mapper.SysLlmConfigMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 激活 LLM 解析器：AI 调用链路与具体模型配置解耦的唯一入口。
 *
 * <p>每次对话开始查询一次（低频，不做缓存，配置变更即时生效），返回主备链：
 * <ul>
 *   <li>主配置 = {@code is_active=1 AND enabled=1}；无激活配置时回落
 *       application.yml 的 deepseek.* 兜底（存量行为不破坏）</li>
 *   <li>备选链 = 其余 {@code enabled=1} 的配置，按创建时间/ID 升序</li>
 * </ul>
 * 主配置调用失败（连接/认证/5xx）时由调用方按链顺序切换备选各重试一次。
 */
@Component
@RequiredArgsConstructor
public class ActiveLlmResolver {

  private final SysLlmConfigMapper mapper;
  private final AiProperties fallback;
  private final AiKeyCipher cipher;

  /** 解析当前主备链（主在前，备按创建序；仅主时链长为 1），Key 解密为原文供调用 */
  public List<LlmEndpoint> resolveChain() {
    List<LlmEndpoint> chain = new ArrayList<>();
    SysLlmConfig primary = mapper.selectOne(new QueryWrapper<SysLlmConfig>()
        .eq("is_active", 1)
        .eq("enabled", 1)
        .last("LIMIT 1"));
    if (primary != null) {
      primary.setApiKey(cipher.decrypt(primary.getApiKey()));
      chain.add(LlmEndpoint.from(primary));
    } else {
      chain.add(new LlmEndpoint(fallback.getBaseUrl(), fallback.getApiKey(), fallback.getModel(),
          fallback.getTimeoutSeconds(), null, null));
    }
    QueryWrapper<SysLlmConfig> q = new QueryWrapper<SysLlmConfig>().eq("enabled", 1);
    if (primary != null) {
      q.ne("id", primary.getId());
    }
    q.orderByAsc("create_time").orderByAsc("id");
    for (SysLlmConfig cfg : mapper.selectList(q)) {
      cfg.setApiKey(cipher.decrypt(cfg.getApiKey()));
      chain.add(LlmEndpoint.from(cfg));
    }
    return chain;
  }
}
