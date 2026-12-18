package com.interviewstar.rag.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.milvus.v2.client.MilvusClientV2;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RedissonClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * RAG outbox 消费者集成测试，使用 H2 与真实 BM25 验证幂等、删除、重试、超时恢复和重建互斥。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@ActiveProfiles("test")
class IndexOutboxWorkerTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private IndexOutboxWorker worker;
    @Autowired
    private Bm25IndexManager bm25IndexManager;

    @MockitoBean
    private MilvusQuestionIndex milvusIndex;
    @MockitoBean
    private IndexRebuildService rebuildService;
    @MockitoBean
    private MilvusClientV2 milvusClient;
    @MockitoBean
    private EmbeddingModel embeddingModel;
    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private RedissonClient redissonClient;

    /**
     * 重置事实表、BM25 索引和外部替身，并默认处于非重建状态。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        bm25IndexManager.replaceAll(List.of());
        reset(milvusIndex, rebuildService);
        when(rebuildService.isRebuilding()).thenReturn(false);
    }

    /**
     * 验证 UPSERT、重复消费与 DELETE 均按稳定题目 ID 幂等。
     */
    @Test
    void upsertDeleteAndRepeatedConsumptionRemainIdempotent() {
        long questionId = insertOfficialQuestion("java official");
        insertOutbox(questionId, "UPSERT", "PENDING", 0, null, null);

        assertThat(worker.processPending()).isEqualTo(1);
        ArgumentCaptor<QuestionIndexDocument> captor = ArgumentCaptor.forClass(QuestionIndexDocument.class);
        verify(milvusIndex).upsert(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo("q_" + questionId);
        assertThat(captor.getValue().getTags()).containsExactly("java");
        assertThat(captor.getValue().getSkills()).containsExactly("spring");
        assertThat(retrieve(null)).extracting(QuestionIndexDocument::getQuestionId)
                .containsExactly(questionId);

        insertOutbox(questionId, "UPSERT", "PENDING", 0, null, null);
        assertThat(worker.processPending()).isEqualTo(1);
        assertThat(retrieve(null)).hasSize(1);
        verify(milvusIndex, times(2)).upsert(any());

        insertOutbox(questionId, "DELETE", "PENDING", 0, null, null);
        assertThat(worker.processPending()).isEqualTo(1);
        assertThat(retrieve(null)).isEmpty();
        verify(milvusIndex).delete(questionId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_index_outbox WHERE status = 'DONE'", Integer.class))
                .isEqualTo(3);
    }

    /**
     * 验证外部索引失败后记录退避，到期重试成功且不重复写入 BM25。
     */
    @Test
    void failedUpsertRetriesAfterBackoffWithoutDuplicatingDocuments() {
        long questionId = insertOfficialQuestion("java retry");
        AtomicInteger attempts = new AtomicInteger();
        doAnswer(invocation -> {
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("模拟 Milvus 不可用");
            }
            return null;
        }).when(milvusIndex).upsert(any());
        insertOutbox(questionId, "UPSERT", "PENDING", 0, null, null);

        assertThat(worker.processPending()).isZero();
        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retry_count FROM question_index_outbox WHERE question_id = ?",
                Integer.class, questionId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT next_retry_at FROM question_index_outbox WHERE question_id = ?",
                LocalDateTime.class, questionId)).isNotNull();

        jdbcTemplate.update("UPDATE question_index_outbox SET next_retry_at = ?",
                LocalDateTime.now().minusSeconds(1));
        assertThat(worker.processPending()).isEqualTo(1);
        assertThat(retrieve(null)).extracting(QuestionIndexDocument::getQuestionId)
                .containsExactly(questionId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_index_outbox WHERE question_id = ?",
                String.class, questionId)).isEqualTo("DONE");
    }

    /**
     * 验证题库禁用后的 UPSERT 会撤销既有索引，而不是留下可见旧文档。
     */
    @Test
    void disabledBankUpsertRemovesPreviouslyIndexedDocument() {
        long questionId = insertOfficialQuestion("java disabled");
        insertOutbox(questionId, "UPSERT", "PENDING", 0, null, null);
        assertThat(worker.processPending()).isEqualTo(1);
        assertThat(retrieve(null)).hasSize(1);

        jdbcTemplate.update("UPDATE question_bank SET status = 'DISABLED'");
        insertOutbox(questionId, "UPSERT", "PENDING", 0, null, null);
        assertThat(worker.processPending()).isEqualTo(1);

        assertThat(retrieve(null)).isEmpty();
        verify(milvusIndex).delete(questionId);
    }

    /**
     * 验证进程重启遗留的超时 PROCESSING 事件能够重新被消费。
     */
    @Test
    void staleProcessingEventIsRecoveredAfterRestart() {
        long questionId = insertOfficialQuestion("java recovery");
        insertOutbox(questionId, "UPSERT", "PROCESSING", 1, null,
                LocalDateTime.now().minusMinutes(10));

        assertThat(worker.processPending()).isEqualTo(1);

        assertThat(retrieve(null)).extracting(QuestionIndexDocument::getQuestionId)
                .containsExactly(questionId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_index_outbox WHERE question_id = ?",
                String.class, questionId)).isEqualTo("DONE");
    }

    /**
     * 验证批次查询后重建开始时不继续抢占事件，避免与全量重建交错。
     */
    @Test
    void rebuildStartingDuringBatchPreventsEventClaim() {
        long questionId = insertOfficialQuestion("java rebuild race");
        insertOutbox(questionId, "UPSERT", "PENDING", 0, null, null);
        when(rebuildService.isRebuilding()).thenReturn(false, true);

        assertThat(worker.processPending()).isZero();

        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_index_outbox WHERE question_id = ?",
                String.class, questionId)).isEqualTo("PENDING");
    }

    /**
     * 验证超过有限重试上限的失败事件不会被无限消费。
     */
    @Test
    void exhaustedFailureIsNotRetriedIndefinitely() {
        long questionId = insertOfficialQuestion("java exhausted");
        insertOutbox(questionId, "UPSERT", "FAILED", 5,
                LocalDateTime.now().minusSeconds(1), null);

        assertThat(worker.processPending()).isZero();

        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retry_count FROM question_index_outbox WHERE question_id = ?",
                Integer.class, questionId)).isEqualTo(5);
    }

    /**
     * 使用真实 BM25 检索官方文档。
     *
     * @param userId 用户 ID，可为空
     * @return 召回结果
     */
    private List<QuestionIndexDocument> retrieve(Long userId) {
        return bm25IndexManager.retrieve(userId, "java", 20);
    }

    /**
     * 插入一个位于 READY/PUBLIC 官方题库中的题目。
     *
     * @param content 题目内容
     * @return 题目 ID
     */
    private long insertOfficialQuestion(String content) {
        jdbcTemplate.update("INSERT INTO question_bank(owner_type, visibility, status, member_only, deleted) "
                + "VALUES ('SYSTEM', 'PUBLIC', 'READY', 0, 0)");
        long bankId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, "
                        + "question_type, difficulty, member_only, owner_type, content_hash, deleted) "
                        + "VALUES (?, ?, 'answer', '[\"java\"]', '[\"spring\"]', 'BASIC', 'MEDIUM', 0, "
                        + "'SYSTEM', ?, 0)",
                "title-" + content, content, "a".repeat(64));
        long questionId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id, question_id) VALUES (?, ?)",
                bankId, questionId);
        return questionId;
    }

    /**
     * 插入指定状态的索引事件。
     *
     * @param questionId 题目 ID
     * @param eventType 事件类型
     * @param status 状态
     * @param retryCount 已重试次数
     * @param nextRetryAt 下次重试时间
     * @param updatedAt 更新时间
     */
    private void insertOutbox(long questionId, String eventType, String status, int retryCount,
                              LocalDateTime nextRetryAt, LocalDateTime updatedAt) {
        jdbcTemplate.update("INSERT INTO question_index_outbox(question_id, event_type, content_hash, "
                        + "status, retry_count, next_retry_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                questionId, eventType, "a".repeat(64), status, retryCount, nextRetryAt,
                updatedAt == null ? LocalDateTime.now() : updatedAt);
    }

    /**
     * 清理表数据，避免测试间共享状态。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }
}
