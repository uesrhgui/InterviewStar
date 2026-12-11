package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * BM25 索引管理测试，验证官方共享、个人隔离、稳定 ID 幂等和全量重建语义。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class Bm25IndexManagerTest {

    private Object manager;

    /**
     * 创建真实 BM25 管理器，实现缺失时明确失败。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        manager = RagTestSupport.construct("Bm25IndexManager");
    }

    /**
     * 验证官方题可被所有用户检索，而个人题仅进入所有者索引。
     */
    @Test
    void officialIndexIsSharedAndPersonalIndexesAreIsolated() throws Exception {
        upsert(RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "java official"));
        upsert(RagTestSupport.document(2, "USER", 7L, List.of(20L), "java personal seven"));
        upsert(RagTestSupport.document(3, "USER", 8L, List.of(30L), "java personal eight"));

        assertThat(ids(retrieve(7L))).containsExactlyInAnyOrder(1L, 2L);
        assertThat(ids(retrieve(8L))).containsExactlyInAnyOrder(1L, 3L);
        assertThat(ids(retrieve(null))).containsExactly(1L);
    }

    /**
     * 验证同一稳定题目 ID 重复写入不会重复召回，删除也可重复执行。
     */
    @Test
    void upsertAndDeleteAreIdempotentByStableQuestionId() throws Exception {
        upsert(RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "java old"));
        upsert(RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "java new"));
        upsert(RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "java new"));

        List<?> results = retrieve(7L);
        assertThat(results).hasSize(1);
        assertThat(RagTestSupport.get(results.get(0), "id")).isEqualTo("q_1");
        assertThat(RagTestSupport.get(results.get(0), "content")).isEqualTo("java new");

        delete(1L);
        delete(1L);
        assertThat(retrieve(7L)).isEmpty();
    }

    /**
     * 验证全量替换会清除 MySQL 已不存在的历史文档和用户索引。
     */
    @Test
    void replaceAllRemovesStaleDocumentsAndUserIndexes() throws Exception {
        upsert(RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "java official"));
        upsert(RagTestSupport.document(2, "USER", 7L, List.of(20L), "java personal"));
        upsert(RagTestSupport.document(3, "USER", 8L, List.of(30L), "java other"));
        List<?> current = List.of(RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "java official"));

        RagTestSupport.call(manager, "replaceAll", new Class<?>[] {List.class}, current);

        assertThat(ids(retrieve(7L))).containsExactly(1L);
        assertThat(ids(retrieve(8L))).containsExactly(1L);
    }

    /**
     * 验证旧实现写入索引的题目标题和参考答案仍可被关键词召回。
     */
    @Test
    void titleAndAnswerRemainSearchable() throws Exception {
        Object document = RagTestSupport.document(1, "SYSTEM", null, List.of(10L), "unrelated body");
        RagTestSupport.set(document, "title", String.class, "UniqueTitleToken");
        RagTestSupport.set(document, "answer", String.class, "UniqueAnswerToken");
        upsert(document);

        assertThat(retrieveQuery("UniqueTitleToken")).hasSize(1);
        assertThat(retrieveQuery("UniqueAnswerToken")).hasSize(1);
    }

    /**
     * 使用指定关键词检索真实 BM25。
     *
     * @param query 查询关键词
     * @return 检索结果
     * @throws Exception 反射调用失败时抛出
     */
    private List<?> retrieveQuery(String query) throws Exception {
        return (List<?>) RagTestSupport.call(manager, "retrieve",
                new Class<?>[] {Long.class, String.class, int.class}, 7L, query, 20);
    }

    /**
     * 调用索引写入方法。
     *
     * @param document 题目文档
     * @throws Exception 反射调用失败时抛出
     */
    private void upsert(Object document) throws Exception {
        Class<?> documentType = RagTestSupport.required("QuestionIndexDocument");
        RagTestSupport.call(manager, "upsert", new Class<?>[] {documentType}, document);
    }

    /**
     * 调用幂等删除方法。
     *
     * @param questionId 题目 ID
     * @throws Exception 反射调用失败时抛出
     */
    private void delete(long questionId) throws Exception {
        RagTestSupport.call(manager, "delete", new Class<?>[] {Long.class}, questionId);
    }

    /**
     * 检索官方与指定用户个人索引。
     *
     * @param userId 用户 ID
     * @return 检索结果
     * @throws Exception 反射调用失败时抛出
     */
    private List<?> retrieve(Long userId) throws Exception {
        return (List<?>) RagTestSupport.call(manager, "retrieve",
                new Class<?>[] {Long.class, String.class, int.class}, userId, "java", 20);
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
}
