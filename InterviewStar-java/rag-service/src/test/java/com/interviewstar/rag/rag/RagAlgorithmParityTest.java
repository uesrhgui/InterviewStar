package com.interviewstar.rag.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alibaba.cloud.ai.document.DocumentWithScore;
import com.alibaba.cloud.ai.model.RerankModel;
import com.alibaba.cloud.ai.model.RerankRequest;
import com.alibaba.cloud.ai.model.RerankResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;

/**
 * RAG 基础算法兼容测试，覆盖 BM25 隔离、RRF 去重、策略分派和 Cross-Encoder 重排。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class RagAlgorithmParityTest {

    /**
     * 验证 BM25 官方共享、个人隔离、幂等写入和全量替换与核心实现一致。
     */
    @Test
    void bm25KeepsOfficialSharedAndPersonalIsolation() {
        Bm25IndexManager manager = new Bm25IndexManager();
        manager.upsert(document(1, "SYSTEM", null, "java official"));
        manager.upsert(document(2, "USER", 7L, "java user seven"));
        manager.upsert(document(3, "USER", 8L, "java user eight"));

        assertThat(manager.retrieve(7L, "java", 20))
                .extracting(QuestionIndexDocument::getQuestionId)
                .containsExactlyInAnyOrder(1L, 2L);
        assertThat(manager.retrieve(8L, "java", 20))
                .extracting(QuestionIndexDocument::getQuestionId)
                .containsExactlyInAnyOrder(1L, 3L);
        assertThat(manager.retrieve(null, "java", 20))
                .extracting(QuestionIndexDocument::getQuestionId)
                .containsExactly(1L);

        manager.upsert(document(1, "SYSTEM", null, "java updated official"));
        assertThat(manager.retrieve(7L, "updated", 20))
                .extracting(QuestionIndexDocument::getQuestionId)
                .containsExactly(1L);
        assertThat(manager.retrieve(7L, "java", 20)).hasSize(2);

        manager.replaceAll(List.of(document(1, "SYSTEM", null, "java current")));
        assertThat(manager.retrieve(7L, "java", 20))
                .extracting(QuestionIndexDocument::getQuestionId)
                .containsExactly(1L);
    }

    /**
     * 验证 RRF 使用 k=60 融合两路并去重写入融合分数。
     */
    @Test
    void rrfFusesAndDeduplicatesByStableId() {
        QuestionIndexDocument shared = document(1, "SYSTEM", null, "java shared");
        QuestionIndexDocument other = document(2, "SYSTEM", null, "java other");

        List<QuestionIndexDocument> results =
                new RRFusion().fuse(List.of(List.of(shared), List.of(shared, other)), 10);

        assertThat(results).extracting(QuestionIndexDocument::getQuestionId).containsExactly(1L, 2L);
        assertThat(results.get(0).getMetadata().get("_rrf_score")).isEqualTo(2.0 / 61.0);
    }

    /**
     * 验证 Reranker 按配置大小写不敏感选择策略，未知类型回退到 llm。
     */
    @Test
    void rerankerSelectsConfiguredStrategyAndFallsBack() {
        RerankStrategy llm = mock(RerankStrategy.class);
        RerankStrategy crossEncoder = mock(RerankStrategy.class);
        RerankStrategy none = mock(RerankStrategy.class);
        when(llm.type()).thenReturn("llm");
        when(crossEncoder.type()).thenReturn("cross-encoder");
        when(none.type()).thenReturn("none");

        assertThat(new Reranker(List.of(llm, crossEncoder, none), "Cross-Encoder").activeType())
                .isEqualTo("cross-encoder");
        assertThat(new Reranker(List.of(llm, none), "unknown").activeType())
                .isEqualTo("llm");
    }

    /**
     * 验证 Cross-Encoder 按模型顺序重排并补回漏返文档。
     */
    @Test
    void crossEncoderReordersAndAppendsMissingDocuments() {
        RerankModel model = mock(RerankModel.class);
        when(model.call(any(RerankRequest.class))).thenReturn(new RerankResponse(List.of(
                scored("q_3", 0.9), scored("q_1", 0.5))));
        @SuppressWarnings("unchecked")
        ObjectProvider<RerankModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        CrossEncoderRerankStrategy strategy =
                new CrossEncoderRerankStrategy(provider, "gte-rerank-v2");

        List<QuestionIndexDocument> results = strategy.rerank("java", List.of(
                document(1, "SYSTEM", null, "aaa"),
                document(2, "SYSTEM", null, "bbb"),
                document(3, "SYSTEM", null, "ccc")), 10);

        assertThat(results).extracting(QuestionIndexDocument::getQuestionId).containsExactly(3L, 1L, 2L);
    }

    /**
     * 创建测试索引文档。
     *
     * @param questionId 题目 ID
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param content 题目正文
     * @return 索引文档
     */
    private QuestionIndexDocument document(long questionId, String ownerType, Long ownerId, String content) {
        return QuestionIndexDocument.builder()
                .id("q_" + questionId)
                .questionId(questionId)
                .title("title-" + questionId)
                .content(content)
                .answer("answer")
                .ownerType(ownerType)
                .ownerId(ownerId)
                .visibility("SYSTEM".equals(ownerType) ? "PUBLIC" : "PRIVATE")
                .bankIds(List.of(10L))
                .contentHash("a".repeat(64))
                .build();
    }

    /**
     * 创建模型评分结果。
     *
     * @param id 文档 ID
     * @param score 相关性分数
     * @return 模型评分结果
     */
    private DocumentWithScore scored(String id, double score) {
        DocumentWithScore result = new DocumentWithScore();
        result.setDocument(Document.builder().id(id).text("text").build());
        result.setScore(score);
        return result;
    }
}
