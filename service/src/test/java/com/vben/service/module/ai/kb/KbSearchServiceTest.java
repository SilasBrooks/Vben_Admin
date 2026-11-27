package com.vben.service.module.ai.kb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vben.service.common.BizException;
import com.vben.service.module.ai.emb.ActiveEmbeddingResolver;
import com.vben.service.module.ai.emb.EmbEndpoint;
import com.vben.service.module.ai.emb.EmbeddingClient;
import com.vben.service.module.ai.emb.EmbVectorCache;
import com.vben.service.module.ai.kb.mapper.KbChunkMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 知识库混合检索服务单测：向量字面量格式、Top-K 收敛（1-10）、空库短路与维度一致性校验、
 * 纯符号查询退化纯向量路径、固定 RRF 融合序截断（无第二阶段重排）、查询向量缓存命中跳过上游。
 */
class KbSearchServiceTest {

  private final KbChunkMapper chunkMapper = Mockito.mock(KbChunkMapper.class);
  private final ActiveEmbeddingResolver resolver = Mockito.mock(ActiveEmbeddingResolver.class);
  private final EmbeddingClient embeddingClient = Mockito.mock(EmbeddingClient.class);
  private final EmbVectorCache vectorCache = Mockito.mock(EmbVectorCache.class);
  private final KbSearchService service =
      new KbSearchService(chunkMapper, resolver, embeddingClient, vectorCache);

  private void stubNonEmptyBase() {
    when(chunkMapper.countAll()).thenReturn(5L);
    EmbEndpoint endpoint = new EmbEndpoint("https://api.example.com", "sk-x", "bge-m3", null, 30);
    when(resolver.requireChain()).thenReturn(List.of(endpoint));
    when(vectorCache.get(anyString(), anyString())).thenReturn(null);
    when(embeddingClient.embedChain(anyList(), anyList()))
        .thenReturn(new EmbeddingClient.EmbedChainResult(List.of(new float[] {0.1f}), 1, endpoint));
    when(chunkMapper.distinctDimensions()).thenReturn(List.of(1));
    when(chunkMapper.hybridSearch(anyString(), anyString(), Mockito.anyInt()))
        .thenReturn(List.of());
  }

  /** 构造 n 条融合候选（content 与 seq 递增可区分） */
  private List<KbSearchHit> candidates(int n) {
    List<KbSearchHit> hits = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      KbSearchHit hit = new KbSearchHit();
      hit.setSeq(i);
      hit.setContent("候选" + i);
      hit.setScore(1.0 / (60 + i + 1));
      hits.add(hit);
    }
    return hits;
  }

  @Test
  void toVectorStringFormatsPgvectorLiteral() {
    assertThat(KbSearchService.toVectorString(new float[] {0.1f, 0.25f, -3f}))
        .isEqualTo("[0.1,0.25,-3.0]");
  }

  @Test
  void topKIsClampedToOneToTen() {
    stubNonEmptyBase();

    service.search("问题", 0);
    verify(chunkMapper).hybridSearch(anyString(), anyString(), eq(1));

    service.search("问题", 99);
    verify(chunkMapper).hybridSearch(anyString(), anyString(), eq(10));
  }

  @Test
  void symbolOnlyQueryFallsBackToVectorSearch() {
    stubNonEmptyBase();
    when(chunkMapper.vectorSearch(anyString(), Mockito.anyInt())).thenReturn(List.of());

    service.search("!!!", 4);
    verify(chunkMapper).vectorSearch(anyString(), eq(4));
    verify(chunkMapper, never()).hybridSearch(anyString(), anyString(), Mockito.anyInt());
  }

  @Test
  void emptyKnowledgeBaseShortCircuits() {
    when(chunkMapper.countAll()).thenReturn(0L);

    assertThat(service.search("问题", 4)).isEmpty();
    verify(resolver, never()).requireChain();
    verify(embeddingClient, never()).embedChain(anyList(), anyList());
  }

  @Test
  void dimensionMismatchRejectsQuery() {
    stubNonEmptyBase();
    when(embeddingClient.embedChain(anyList(), anyList()))
        .thenReturn(new EmbeddingClient.EmbedChainResult(
            List.of(new float[1024]), 1024,
            new EmbEndpoint("https://api.example.com", "sk-x", "bge-m3", null, 30)));
    when(chunkMapper.distinctDimensions()).thenReturn(List.of(768));

    // 混选型期间：查询维度与库中维度不一致直接报错，而非返回错配的相似度
    assertThatThrownBy(() -> service.search("问题", 4)).isInstanceOf(BizException.class);
  }

  @Test
  void cachedQuerySkipsUpstreamOnSecondSearch() {
    stubNonEmptyBase();

    // 第一次：缓存未命中 → 调上游并按实际模型写缓存
    service.search("问题", 4);
    verify(embeddingClient, times(1)).embedChain(anyList(), anyList());
    verify(vectorCache, times(1)).put(eq("bge-m3"), eq("问题"), any());

    // 第二次：命中缓存 → 上游零调用，检索照常执行
    when(vectorCache.get(anyString(), anyString())).thenReturn(new float[] {0.1f});
    service.search("问题", 4);
    verify(embeddingClient, times(1)).embedChain(anyList(), anyList());
  }

  @Test
  void keepsRrfOrderWithNarrowRecall() {
    stubNonEmptyBase();
    when(chunkMapper.hybridSearch(anyString(), anyString(), Mockito.anyInt()))
        .thenReturn(candidates(8));

    List<KbSearchHit> hits = service.search("问题", 4);

    // 固定 RRF 融合序：召回宽度即 Top-K，超出部分按融合顺序截断
    verify(chunkMapper).hybridSearch(anyString(), anyString(), eq(4));
    assertThat(hits).hasSize(4);
    assertThat(hits.get(0).getSeq()).isEqualTo(0);
    assertThat(hits.get(3).getSeq()).isEqualTo(3);
  }
}
