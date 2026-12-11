package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * RRF 融合测试，验证双路结果按稳定题目 ID 去重且权限元数据不丢失。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class RRFusionTest {

    /**
     * 验证同一题目在向量与关键词两路出现时仅保留一个融合结果。
     */
    @Test
    void fusesDuplicateQuestionIdsWithoutLosingPermissionMetadata() throws Exception {
        Object fusion = RagTestSupport.construct("RRFusion");
        Object shared = RagTestSupport.document(1, "USER", 7L, List.of(11L), "java shared");
        Object other = RagTestSupport.document(2, "SYSTEM", null, List.of(10L), "java other");

        List<?> results = (List<?>) RagTestSupport.call(fusion, "fuse", new Class<?>[] {List.class, int.class},
                List.of(List.of(shared), List.of(shared, other)), 10);

        assertThat(results).hasSize(2);
        Object first = results.get(0);
        assertThat(RagTestSupport.questionId(first)).isEqualTo(1L);
        assertThat(RagTestSupport.get(first, "ownerId")).isEqualTo(7L);
        assertThat(RagTestSupport.get(first, "bankIds")).isEqualTo(List.of(11L));
        assertThat(((java.util.Map<?, ?>) RagTestSupport.get(first, "metadata")).get("_rrf_score"))
                .isInstanceOf(Number.class);
    }
}
