package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import com.interviewstar.platform.model.dto.questions.QuestionQuery;
import com.interviewstar.platform.service.questions.QuestionQueryFacade;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 混合检索测试，验证双路召回、MySQL 权限复核、题库范围、Rerank 边界和明确降级。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class HybridQuestionRetrieverTest {

    private MilvusQuestionIndex milvus;
    private Bm25IndexManager bm25;
    private Reranker reranker;
    private IndexRebuildService rebuildService;
    private FakeQuestionQueryFacade facade;
    private Object retriever;

    /**
     * 创建真实 RRF/BM25 与待测混合检索器，外部向量、模型和重建状态使用可控边界。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        milvus = mock(MilvusQuestionIndex.class);
        bm25 = new Bm25IndexManager();
        reranker = mock(Reranker.class);
        rebuildService = mock(IndexRebuildService.class);
        facade = new FakeQuestionQueryFacade();
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> invocation.getArgument(1));
        retriever = createRetriever(bm25);
    }

    /**
     * 验证陈旧索引中的他人私有题会被 MySQL 权限复核移除，官方与本人题正常返回。
     */
    @Test
    void retrievalReturnsOnlyMysqlAuthorizedOfficialAndOwnQuestions() throws Exception {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10);
        QuestionIndexDocument own = document(2, "USER", 7L, 20);
        QuestionIndexDocument foreign = document(3, "USER", 99L, 30);
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(official, own, foreign));
        facade.register(7L, dto(official), dto(own));

        List<?> results = retrieve(7L, null);

        assertThat(ids(results)).containsExactlyInAnyOrder(1L, 2L);
    }

    /**
     * 验证 bankIds 只收窄权限范围，异常 Rerank 注入的他人文档也无法扩大最终集合。
     */
    @Test
    void bankIdsNarrowScopeAndRerankCannotInjectForeignDocuments() throws Exception {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10);
        QuestionIndexDocument ownOtherBank = document(2, "USER", 7L, 20);
        QuestionIndexDocument foreign = document(3, "USER", 99L, 30);
        when(milvus.search(any(), any(), anyString(), anyInt()))
                .thenReturn(List.of(official, ownOtherBank, foreign));
        facade.register(7L, dto(official), dto(ownOtherBank));
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            List<QuestionIndexDocument> candidates = new ArrayList<>(invocation.getArgument(1));
            candidates.add(0, foreign);
            return candidates;
        });

        List<?> results = retrieve(7L, List.of(10L));

        assertThat(ids(results)).containsExactly(1L);
    }

    /**
     * 验证无权高分候选占用 topK 时，后续有权候选仍会进入权限复核和最终结果。
     */
    @Test
    void unauthorizedTopCandidatesDoNotCrowdOutAuthorizedResults() throws Exception {
        QuestionIndexDocument foreign = document(3, "USER", 99L, 30);
        QuestionIndexDocument own = document(2, "USER", 7L, 20);
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(foreign, own));
        facade.register(7L, dto(own));

        List<?> results = (List<?>) RagTestSupport.call(retriever, "retrieve",
                new Class<?>[] {Long.class, List.class, String.class, int.class}, 7L, null, "java", 1);

        assertThat(ids(results)).containsExactly(2L);
    }

    /**
     * 验证超过 candidateLimit 的错题库高分 BM25 文档不会挤掉指定题库结果。
     */
    @Test
    void bm25FiltersRequestedBanksBeforeCandidateTruncation() throws Exception {
        QuestionIndexDocument target = document(1, "USER", 7L, 10);
        bm25.upsert(target);
        List<QuestionDTO> visible = new ArrayList<>();
        visible.add(dto(target));
        for (int i = 0; i < 11; i++) {
            QuestionIndexDocument otherBank = document(100 + i, "USER", 7L, 20);
            otherBank.setContent("java java java higher score " + i);
            bm25.upsert(otherBank);
            visible.add(dto(otherBank));
        }
        facade.register(7L, visible.toArray(QuestionDTO[]::new));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenThrow(new IllegalStateException("Milvus 不可用"));

        List<?> results = retrieve(7L, List.of(10L));

        assertThat(ids(results)).containsExactly(1L);
    }

    /**
     * 验证远程 Rerank 期间撤销题库权限后，第二次 MySQL 复核会阻止旧 DTO 返回。
     */
    @Test
    void permissionRevokedDuringRerankIsRecheckedAgainstMysql() throws Exception {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10);
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(official));
        facade.register(7L, dto(official));
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            facade.revoke(7L, 1L);
            return invocation.getArgument(1);
        });

        assertThat(retrieve(7L, null)).isEmpty();
    }

    /**
     * 验证远程 Rerank 期间发生的题目编辑使用第二次 MySQL 查询的新 DTO，而非旧快照。
     */
    @Test
    void questionEditedDuringRerankUsesFreshMysqlDto() throws Exception {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10);
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(official));
        facade.register(7L, dto(official));
        QuestionDTO edited = dto(official);
        edited.setContent("重排期间更新后的题目");
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            facade.register(7L, edited);
            return invocation.getArgument(1);
        });

        List<?> results = retrieve(7L, null);

        assertThat(results).hasSize(1);
        QuestionDTO result = (QuestionDTO) RagTestSupport.get(results.get(0), "question");
        assertThat(result.getContent()).isEqualTo("重排期间更新后的题目");
    }

    /**
     * 验证第二次 MySQL 查询只刷新原候选，Rerank 不能加入另一道虽有权但不在召回集合中的题。
     */
    @Test
    void rerankCannotInjectAuthorizedQuestionOutsideInitialCandidates() throws Exception {
        QuestionIndexDocument original = document(1, "SYSTEM", null, 10);
        QuestionIndexDocument injected = document(2, "SYSTEM", null, 10);
        when(milvus.search(any(), any(), anyString(), anyInt())).thenReturn(List.of(original));
        facade.register(7L, dto(original), dto(injected));
        when(reranker.rerank(anyString(), anyList(), anyInt())).thenAnswer(invocation -> {
            List<QuestionIndexDocument> candidates = new ArrayList<>(invocation.getArgument(1));
            candidates.add(0, injected);
            return candidates;
        });

        List<?> results = retrieve(7L, null);

        assertThat(ids(results)).containsExactly(1L);
    }

    /**
     * 验证全量重建期间返回明确 INDEX_REBUILDING 降级，不伪装为空题库。
     */
    @Test
    void rebuildingReturnsExplicitIndexRebuildingStatus() {
        when(rebuildService.isRebuilding()).thenReturn(true);

        assertThatThrownBy(() -> retrieve(7L, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("INDEX_REBUILDING");
    }

    /**
     * 验证 Milvus 故障时仍可使用经 MySQL 权限复核的 BM25 结果。
     */
    @Test
    void milvusFailureFallsBackToAuthorizedBm25Results() throws Exception {
        QuestionIndexDocument official = document(1, "SYSTEM", null, 10);
        bm25.upsert(official);
        bm25.upsert(document(3, "USER", 99L, 30));
        facade.register(7L, dto(official));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenThrow(new IllegalStateException("Milvus 不可用"));

        List<?> results = retrieve(7L, null);

        assertThat(ids(results)).containsExactly(1L);
    }

    /**
     * 验证两路索引同时故障时抛出明确 RAG 不可用错误，而非伪造空召回。
     */
    @Test
    void bothRetrieversUnavailableReturnsExplicitFailure() throws Exception {
        Bm25IndexManager failingBm25 = mock(Bm25IndexManager.class);
        when(failingBm25.retrieve(any(), anyString(), anyInt())).thenThrow(new IllegalStateException("BM25 不可用"));
        when(milvus.search(any(), any(), anyString(), anyInt())).thenThrow(new IllegalStateException("Milvus 不可用"));
        retriever = createRetriever(failingBm25);

        assertThatThrownBy(() -> retrieve(7L, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("RAG检索不可用");
    }

    /**
     * 创建待测混合检索器。
     *
     * @param bm25Manager BM25 实现或外部故障替身
     * @return 混合检索器
     * @throws Exception 反射创建失败时抛出
     */
    private Object createRetriever(Bm25IndexManager bm25Manager) throws Exception {
        return RagTestSupport.construct("HybridQuestionRetriever", new Class<?>[] {
                MilvusQuestionIndex.class, Bm25IndexManager.class, RRFusion.class,
                Reranker.class, QuestionQueryFacade.class, IndexRebuildService.class
        }, milvus, bm25Manager, new RRFusion(), reranker, facade, rebuildService);
    }

    /**
     * 调用统一混合检索入口。
     *
     * @param userId 用户 ID
     * @param bankIds 题库范围
     * @return 已授权检索结果
     * @throws Exception 反射调用失败时抛出
     */
    private List<?> retrieve(Long userId, List<Long> bankIds) throws Exception {
        return (List<?>) RagTestSupport.call(retriever, "retrieve",
                new Class<?>[] {Long.class, List.class, String.class, int.class}, userId, bankIds, "java", 10);
    }

    /**
     * 创建固定题目文档。
     *
     * @param questionId 题目 ID
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param bankId 题库 ID
     * @return 索引文档
     * @throws Exception 反射创建失败时抛出
     */
    private QuestionIndexDocument document(long questionId, String ownerType, Long ownerId, long bankId)
            throws Exception {
        return (QuestionIndexDocument) RagTestSupport.document(
                questionId, ownerType, ownerId, List.of(bankId), "java question " + questionId);
    }

    /**
     * 将索引文档转换为独立 MySQL 权限视图，避免测试期望复用待测映射逻辑。
     *
     * @param document 索引文档
     * @return MySQL 题目视图
     */
    private QuestionDTO dto(QuestionIndexDocument document) {
        QuestionDTO dto = new QuestionDTO();
        dto.setId(document.getQuestionId());
        dto.setTitle(document.getTitle());
        dto.setContent(document.getContent());
        dto.setAnswer(document.getAnswer());
        dto.setTags(document.getTags());
        dto.setSkills(document.getSkills());
        dto.setQuestionType(document.getQuestionType());
        dto.setDifficulty(document.getDifficulty());
        dto.setOwnerType(document.getOwnerType());
        dto.setOwnerId(document.getOwnerId());
        dto.setBankIds(document.getBankIds());
        dto.setContentHash(document.getContentHash());
        return dto;
    }

    /**
     * 提取结果题目 ID。
     *
     * @param results 检索结果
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

    /**
     * 可控 MySQL 只读门面替身，仅提供每个用户明确可访问的题目事实。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static final class FakeQuestionQueryFacade implements QuestionQueryFacade {

        private final Map<Long, List<QuestionDTO>> accessible = new HashMap<>();

        /**
         * 注册用户与可访问题目集合。
         *
         * @param userId 用户 ID
         * @param questions 可访问题目
         */
        void register(Long userId, QuestionDTO... questions) {
            accessible.put(userId, List.of(questions));
        }

        /**
         * 在重排回调中撤销指定题目的访问权，模拟 MySQL 当前事实变化。
         *
         * @param userId 用户 ID
         * @param questionId 被撤销的题目 ID
         */
        void revoke(Long userId, Long questionId) {
            accessible.computeIfPresent(userId, (id, questions) -> questions.stream()
                    .filter(question -> !questionId.equals(question.getId()))
                    .toList());
        }

        /**
         * 返回当前用户可访问题目分页，本测试不依赖该入口。
         *
         * @param userId 用户 ID
         * @param query 查询条件
         * @return 可访问题目分页
         */
        @Override
        public Page<QuestionDTO> searchAccessible(Long userId, QuestionQuery query) {
            Page<QuestionDTO> page = new Page<>();
            page.setRecords(accessible.getOrDefault(userId, List.of()));
            return page;
        }

        /**
         * 按 ID 过滤当前用户可访问题目，模拟既有 MySQL 权限门面契约。
         *
         * @param userId 用户 ID
         * @param ids 请求题目 ID
         * @return 可访问题目
         */
        @Override
        public List<QuestionDTO> findAccessible(Long userId, Collection<Long> ids) {
            return accessible.getOrDefault(userId, List.of()).stream()
                    .filter(question -> ids.contains(question.getId()))
                    .toList();
        }
    }
}
