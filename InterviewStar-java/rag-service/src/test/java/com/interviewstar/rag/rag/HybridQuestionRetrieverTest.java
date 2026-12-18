package com.interviewstar.rag.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.interviewstar.rag.common.exception.BusinessException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 独立 RAG 混合检索测试，验证双路召回、权限复核、题库收窄、重排边界和降级行为。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class HybridQuestionRetrieverTest {

    private MilvusQuestionIndex milvus;
    private Bm25IndexManager bm25;
    private Reranker reranker;
    private IndexRebuildService rebuildService;
    private RagQuestionAccessService accessService;
    private Map<Long, List<Long>> accessible;
    private HybridQuestionRetriever retriever;

    /**
     * 创建真实 BM25/RRF、可控权限映射与外部检索替身。
     */
    @BeforeEach
    void setUp() {
        milvus = mock(MilvusQuestionIndex.class);
        bm25 = new Bm25IndexManager();
        reranker = mock(Reranker.class);
        rebuildService = mock(IndexRebuildService.class);
        accessService = mock(RagQuestionAccessService.class);
        accessible = new LinkedHashMap<>();
        when(accessService.findAccessibleQuestionBanks(any(), anyCollection())).thenAnswer(invocation -> {
            Collection<Long> requestedIds = invocation.getArgument(1);
            Map<Long, List<Long>> result = new LinkedHashMap<>();
            accessible.forEach((questionId, bankIds) -> {
                if (requestedIds.contains(questionId)) {
                    result.put(questionId, bankIds);
                }
            });
            return result;
        });
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> invocation.getArgument(1));
        retriever = new HybridQuestionRetriever(
                milvus, bm25, new RRFusion(), reranker, accessService, rebuildService);
    }

    /**
     * 验证陈旧索引中的他人私有题会被 MySQL 权限复核移除，官方与本人题正常返回。
     */
    @Test
    void retrievalReturnsOnlyMysqlAuthorizedOfficialAndOwnQuestions() {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10, "java official");
        QuestionIndexDocument own = document(2, "USER", 7L, 20, "java own");
        QuestionIndexDocument foreign = document(3, "USER", 99L, 30, "java foreign");
        accessible.put(1L, List.of(10L));
        accessible.put(2L, List.of(20L));
        when(milvus.search(any(), any(), anyString(), anyInt()))
                .thenReturn(List.of(official, own, foreign));

        List<RetrievedQuestion> results = retrieve(7L, null, 10);

        assertThat(ids(results)).containsExactlyInAnyOrder(1L, 2L);
        assertThat(results).allMatch(result -> "milvus".equals(result.source()));
    }

    /**
     * 验证 bankIds 只收窄权限范围，异常 Rerank 注入的文档无法扩大最终集合。
     */
    @Test
    void bankIdsNarrowScopeAndRerankCannotInjectForeignDocuments() {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10, "java official");
        QuestionIndexDocument ownOtherBank = document(2, "USER", 7L, 20, "java other bank");
        QuestionIndexDocument foreign = document(3, "USER", 99L, 30, "java foreign");
        accessible.put(1L, List.of(10L));
        accessible.put(2L, List.of(20L));
        when(milvus.search(any(), any(), anyString(), anyInt()))
                .thenReturn(List.of(official, ownOtherBank, foreign));
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            List<QuestionIndexDocument> candidates = new ArrayList<>(invocation.getArgument(1));
            candidates.add(0, foreign);
            return candidates;
        });

        List<RetrievedQuestion> results = retrieve(7L, List.of(10L), 10);

        assertThat(ids(results)).containsExactly(1L);
    }

    /**
     * 验证远程 Rerank 期间撤销权限后，第二次 MySQL 复核会阻止旧候选返回。
     */
    @Test
    void permissionRevokedDuringRerankIsRecheckedAgainstMysql() {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10, "java official");
        accessible.put(1L, List.of(10L));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(official));
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            accessible.remove(1L);
            return invocation.getArgument(1);
        });

        assertThat(retrieve(7L, null, 10)).isEmpty();
    }

    /**
     * 验证 Rerank 不能注入虽然有权但不在初始召回集合中的题目。
     */
    @Test
    void rerankCannotInjectAuthorizedQuestionOutsideInitialCandidates() {
        QuestionIndexDocument original = document(1, "SYSTEM", null, 10, "java original");
        QuestionIndexDocument injected = document(2, "SYSTEM", null, 10, "java injected");
        accessible.put(1L, List.of(10L));
        accessible.put(2L, List.of(10L));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(original));
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            List<QuestionIndexDocument> candidates = new ArrayList<>(invocation.getArgument(1));
            candidates.add(0, injected);
            return candidates;
        });

        List<RetrievedQuestion> results = retrieve(7L, null, 10);

        assertThat(ids(results)).containsExactly(1L);
    }

    /**
     * 验证无权高分候选占用 topK 时，后续有权候选仍可进入最终结果。
     */
    @Test
    void unauthorizedTopCandidatesDoNotCrowdOutAuthorizedResults() {
        QuestionIndexDocument foreign = document(3, "USER", 99L, 30, "java foreign");
        QuestionIndexDocument own = document(2, "USER", 7L, 20, "java own");
        accessible.put(2L, List.of(20L));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(foreign, own));

        List<RetrievedQuestion> results = retrieve(7L, null, 1);

        assertThat(ids(results)).containsExactly(2L);
    }

    /**
     * 验证超过候选上限的错题库 BM25 文档不会挤掉指定题库结果。
     */
    @Test
    void bm25FiltersRequestedBanksBeforeCandidateTruncation() {
        QuestionIndexDocument target = document(1, "USER", 7L, 10, "java target");
        bm25.upsert(target);
        accessible.put(1L, List.of(10L));
        for (int i = 0; i < 11; i++) {
            QuestionIndexDocument otherBank = document(100 + i, "USER", 7L, 20, "java java java other " + i);
            bm25.upsert(otherBank);
            accessible.put(otherBank.getQuestionId(), List.of(20L));
        }
        when(milvus.search(any(), any(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("Milvus 不可用"));

        List<RetrievedQuestion> results = retrieve(7L, List.of(10L), 10);

        assertThat(ids(results)).containsExactly(1L);
        assertThat(results.get(0).source()).isEqualTo("bm25");
    }

    /**
     * 验证双路同时召回同一题时来源标记为 hybrid。
     */
    @Test
    void bothBranchesProduceHybridSource() {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10, "java official");
        bm25.upsert(official);
        accessible.put(1L, List.of(10L));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(official));

        List<RetrievedQuestion> results = retrieve(null, null, 10);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).source()).isEqualTo("hybrid");
    }

    /**
     * 验证 Milvus 故障时仍可使用经权限复核的 BM25 结果。
     */
    @Test
    void milvusFailureFallsBackToAuthorizedBm25Results() {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10, "java official");
        bm25.upsert(official);
        bm25.upsert(document(3, "USER", 99L, 30, "java foreign"));
        accessible.put(1L, List.of(10L));
        when(milvus.search(any(), any(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("Milvus 不可用"));

        List<RetrievedQuestion> results = retrieve(7L, null, 10);

        assertThat(ids(results)).containsExactly(1L);
        assertThat(results.get(0).source()).isEqualTo("bm25");
    }

    /**
     * 验证两路索引同时故障时抛出明确 RAG 不可用错误。
     */
    @Test
    void bothRetrieversUnavailableReturnsExplicitFailure() {
        Bm25IndexManager failingBm25 = mock(Bm25IndexManager.class);
        when(failingBm25.retrieve(any(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("BM25 不可用"));
        when(milvus.search(any(), any(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("Milvus 不可用"));
        retriever = new HybridQuestionRetriever(
                milvus, failingBm25, new RRFusion(), reranker, accessService, rebuildService);

        assertThatThrownBy(() -> retrieve(7L, null, 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("RAG检索不可用");
    }

    /**
     * 验证全量重建期间返回明确 INDEX_REBUILDING 降级状态。
     */
    @Test
    void rebuildingReturnsExplicitIndexRebuildingStatus() {
        when(rebuildService.isRebuilding()).thenReturn(true);

        assertThatThrownBy(() -> retrieve(7L, null, 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("INDEX_REBUILDING");
    }

    /**
     * 调用混合检索入口。
     *
     * @param userId 用户 ID
     * @param bankIds 题库范围
     * @param topK 返回上限
     * @return 检索结果
     */
    private List<RetrievedQuestion> retrieve(Long userId, List<Long> bankIds, int topK) {
        return retriever.retrieve(userId, bankIds, "java", topK);
    }

    /**
     * 创建测试索引文档。
     *
     * @param questionId 题目 ID
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param bankId 题库 ID
     * @param content 题目正文
     * @return 索引文档
     */
    private QuestionIndexDocument document(long questionId, String ownerType, Long ownerId,
                                           long bankId, String content) {
        return QuestionIndexDocument.builder()
                .id("q_" + questionId)
                .questionId(questionId)
                .title("title-" + questionId)
                .content(content)
                .answer("answer")
                .questionType("BASIC")
                .difficulty("MEDIUM")
                .tags(List.of("java"))
                .skills(List.of("java"))
                .ownerType(ownerType)
                .ownerId(ownerId)
                .visibility("SYSTEM".equals(ownerType) ? "PUBLIC" : "PRIVATE")
                .bankIds(List.of(bankId))
                .contentHash("a".repeat(64))
                .build();
    }

    /**
     * 提取结果题目 ID。
     *
     * @param results 检索结果
     * @return 题目 ID 列表
     */
    private List<Long> ids(List<RetrievedQuestion> results) {
        return results.stream().map(RetrievedQuestion::questionId).toList();
    }
}
