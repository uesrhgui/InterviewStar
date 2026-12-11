package com.interviewstar.platform.rag;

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
 * CrossEncoder 重排测试，迁移旧模型顺序映射、漏返补回、截断和不可用降级场景。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class CrossEncoderRerankStrategyTest {

    /**
     * 验证策略标识保持旧值。
     */
    @Test
    void typeIsCrossEncoder() throws Exception {
        assertThat(RagTestSupport.call(strategy(null), "type", new Class<?>[0])).isEqualTo("cross-encoder");
    }

    /**
     * 验证按模型返回顺序映射回原始完整文档。
     */
    @Test
    void rerankReordersByModelOutput() throws Exception {
        RerankModel model = mock(RerankModel.class);
        when(model.call(any(RerankRequest.class))).thenReturn(new RerankResponse(List.of(
                scored("q_3", 0.9), scored("q_1", 0.5), scored("q_2", 0.1))));

        List<?> output = rerank(strategy(model), 10);

        assertThat(ids(output)).containsExactly(3L, 1L, 2L);
    }

    /**
     * 验证模型漏返文档按原顺序补回，不缩小召回集合。
     */
    @Test
    void rerankAppendsMissingDocuments() throws Exception {
        RerankModel model = mock(RerankModel.class);
        when(model.call(any(RerankRequest.class))).thenReturn(new RerankResponse(List.of(
                scored("q_3", 0.9), scored("q_1", 0.5))));

        List<?> output = rerank(strategy(model), 10);

        assertThat(ids(output)).containsExactly(3L, 1L, 2L);
    }

    /**
     * 验证完整排序后按 topN 截断。
     */
    @Test
    void rerankTruncatesToTopN() throws Exception {
        RerankModel model = mock(RerankModel.class);
        when(model.call(any(RerankRequest.class))).thenReturn(new RerankResponse(List.of(
                scored("q_3", 0.9), scored("q_1", 0.5), scored("q_2", 0.1))));

        assertThat(ids(rerank(strategy(model), 2))).containsExactly(3L, 1L);
    }

    /**
     * 验证模型不可用和调用异常均保持原召回顺序。
     */
    @Test
    void rerankDegradesWhenModelUnavailableOrFailing() throws Exception {
        assertThat(ids(rerank(strategy(null), 10))).containsExactly(1L, 2L, 3L);
        RerankModel failing = mock(RerankModel.class);
        when(failing.call(any(RerankRequest.class))).thenThrow(new RuntimeException("api error"));
        assertThat(ids(rerank(strategy(failing), 10))).containsExactly(1L, 2L, 3L);
    }

    /**
     * 创建带指定模型提供器的真实重排策略。
     *
     * @param model 重排模型
     * @return 策略实例
     * @throws Exception 反射创建失败时抛出
     */
    private Object strategy(RerankModel model) throws Exception {
        @SuppressWarnings("unchecked")
        ObjectProvider<RerankModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        return RagTestSupport.construct("CrossEncoderRerankStrategy",
                new Class<?>[] {ObjectProvider.class, String.class}, provider, "gte-rerank-v2");
    }

    /**
     * 对三个固定题目执行真实重排逻辑。
     *
     * @param strategy 策略实例
     * @param topN 返回条数
     * @return 重排结果
     * @throws Exception 反射调用失败时抛出
     */
    private List<?> rerank(Object strategy, int topN) throws Exception {
        List<Object> documents = List.of(
                RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "aaa"),
                RagTestSupport.document(2, "SYSTEM", null, List.of(10L), "bbb"),
                RagTestSupport.document(3, "SYSTEM", null, List.of(10L), "ccc"));
        return (List<?>) RagTestSupport.call(strategy, "rerank",
                new Class<?>[] {String.class, List.class, int.class}, "q", documents, topN);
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

    /**
     * 提取重排结果题目 ID。
     *
     * @param results 重排结果
     * @return 题目 ID 列表
     */
    private List<Long> ids(List<?> results) {
        return results.stream().map(result -> {
            try {
                return RagTestSupport.questionId(result);
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
        }).toList();
    }
}
