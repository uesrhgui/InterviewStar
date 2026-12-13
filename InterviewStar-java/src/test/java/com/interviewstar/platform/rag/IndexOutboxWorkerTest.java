package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.mapper.questions.QuestionBankMapper;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionIndexOutboxMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import io.milvus.v2.client.MilvusClientV2;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 索引 outbox 集成测试，使用真实 MySQL 和 BM25 验证幂等消费、删除、有限重试与重启恢复。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class IndexOutboxWorkerTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册独立 MySQL、Redis 与测试密钥。
     *
     * @param registry 动态属性注册器
     */
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> 6379);
        registry.add("spring.data.redis.database", () -> 15);
        registry.add("platform.jwt.secret", () -> TEST_SECRET);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private QuestionIndexOutboxMapper outboxMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private QuestionBankMapper bankMapper;
    @Autowired
    private QuestionBankQuestionMapper relationMapper;
    @Autowired
    private PlatformProperties properties;

    @MockitoBean
    private MilvusClientV2 milvusClient;
    @MockitoBean
    private EmbeddingModel embeddingModel;

    private Object milvus;
    private Object bm25;
    private Object rebuildService;
    private Object worker;

    /**
     * 清理事实数据并创建真实 worker、真实 BM25 与可控外部索引边界。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        milvus = mock(RagTestSupport.required("MilvusQuestionIndex"));
        bm25 = RagTestSupport.construct("Bm25IndexManager");
        rebuildService = mock(RagTestSupport.required("IndexRebuildService"));
        worker = RagTestSupport.construct("IndexOutboxWorker", new Class<?>[] {
                QuestionIndexOutboxMapper.class, QuestionMapper.class, QuestionBankMapper.class,
                QuestionBankQuestionMapper.class, RagTestSupport.required("MilvusQuestionIndex"),
                RagTestSupport.required("Bm25IndexManager"), RagTestSupport.required("IndexRebuildService"),
                PlatformProperties.class, com.interviewstar.platform.metrics.PlatformMetrics.class
        }, outboxMapper, questionMapper, bankMapper, relationMapper, milvus, bm25, rebuildService, properties,
                new com.interviewstar.platform.metrics.PlatformMetrics(
                        new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));
    }

    /**
     * 清理测试间共享数据。
     */
    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    /**
     * 验证 UPSERT、重复消费和 DELETE 均按稳定题目 ID 幂等。
     */
    @Test
    void upsertDeleteAndRepeatedConsumptionRemainIdempotent() throws Exception {
        long questionId = insertOfficialQuestion("java official");
        insertOutbox(questionId, "UPSERT", "PENDING", 0);

        assertThat(process()).isEqualTo(1);
        assertThat(ids(retrieve(null))).containsExactly(questionId);
        insertOutbox(questionId, "UPSERT", "PENDING", 0);
        assertThat(process()).isEqualTo(1);
        assertThat(ids(retrieve(null))).containsExactly(questionId);
        assertThat(process()).isZero();

        insertOutbox(questionId, "DELETE", "PENDING", 0);
        assertThat(process()).isEqualTo(1);
        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_index_outbox WHERE status = 'DONE'", Integer.class)).isEqualTo(3);
    }

    /**
     * 验证外部索引失败后记录退避，到期重试成功且不重复写入 BM25。
     */
    @Test
    void failedUpsertRetriesAfterBackoffWithoutDuplicatingDocuments() throws Exception {
        long questionId = insertOfficialQuestion("java retry");
        failFirstMilvusUpsert();
        insertOutbox(questionId, "UPSERT", "PENDING", 0);

        assertThat(process()).isZero();
        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retry_count FROM question_index_outbox WHERE question_id = ?", Integer.class, questionId))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT next_retry_at FROM question_index_outbox WHERE question_id = ?",
                java.time.LocalDateTime.class, questionId)).isNotNull();

        jdbcTemplate.update("UPDATE question_index_outbox SET next_retry_at = DATE_SUB(NOW(3), INTERVAL 1 SECOND)");
        assertThat(process()).isEqualTo(1);
        assertThat(ids(retrieve(null))).containsExactly(questionId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_index_outbox WHERE question_id = ?", String.class, questionId))
                .isEqualTo("DONE");
    }

    /**
     * 验证题库禁用后的 UPSERT 会撤销既有索引，而不是留下可见旧文档。
     */
    @Test
    void disabledBankUpsertRemovesPreviouslyIndexedDocument() throws Exception {
        long questionId = insertOfficialQuestion("java disabled");
        insertOutbox(questionId, "UPSERT", "PENDING", 0);
        assertThat(process()).isEqualTo(1);
        assertThat(retrieve(null)).hasSize(1);

        jdbcTemplate.update("UPDATE question_bank SET status = 'DISABLED'");
        insertOutbox(questionId, "UPSERT", "PENDING", 0);
        assertThat(process()).isEqualTo(1);

        assertThat(retrieve(null)).isEmpty();
    }

    /**
     * 验证进程重启遗留的超时 PROCESSING 事件能够重新被消费。
     */
    @Test
    void staleProcessingEventIsRecoveredAfterRestart() throws Exception {
        long questionId = insertOfficialQuestion("java recovery");
        insertOutbox(questionId, "UPSERT", "PROCESSING", 1);
        jdbcTemplate.update("UPDATE question_index_outbox SET updated_at = DATE_SUB(NOW(3), INTERVAL 10 MINUTE)");

        assertThat(process()).isEqualTo(1);

        assertThat(ids(retrieve(null))).containsExactly(questionId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_index_outbox WHERE question_id = ?", String.class, questionId))
                .isEqualTo("DONE");
    }

    /**
     * 验证批次查询后重建开始时不会继续抢占事件，避免全量快照与增量写入交错。
     */
    @Test
    void rebuildStartingDuringBatchPreventsEventClaim() throws Exception {
        long questionId = insertOfficialQuestion("java rebuild race");
        insertOutbox(questionId, "UPSERT", "PENDING", 0);
        org.mockito.Mockito.when(rebuildService.getClass().getMethod("isRebuilding").invoke(rebuildService))
                .thenReturn(false, true);

        assertThat(process()).isZero();

        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM question_index_outbox WHERE question_id = ?", String.class, questionId))
                .isEqualTo("PENDING");
    }

    /**
     * 验证超过有限重试上限的失败事件不会被无限消费。
     */
    @Test
    void exhaustedFailureIsNotRetriedIndefinitely() throws Exception {
        long questionId = insertOfficialQuestion("java exhausted");
        insertOutbox(questionId, "UPSERT", "FAILED", 5);
        jdbcTemplate.update("UPDATE question_index_outbox SET next_retry_at = DATE_SUB(NOW(3), INTERVAL 1 SECOND)");

        assertThat(process()).isZero();
        assertThat(retrieve(null)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retry_count FROM question_index_outbox WHERE question_id = ?", Integer.class, questionId))
                .isEqualTo(5);
    }

    /**
     * 调用真实 worker 处理当前批次。
     *
     * @return 成功处理数量
     * @throws Exception 反射调用失败时抛出
     */
    private int process() throws Exception {
        return (Integer) RagTestSupport.call(worker, "processPending", new Class<?>[0]);
    }

    /**
     * 使用真实 BM25 检索官方文档。
     *
     * @param userId 用户 ID
     * @return 召回结果
     * @throws Exception 反射调用失败时抛出
     */
    private List<?> retrieve(Long userId) throws Exception {
        return (List<?>) RagTestSupport.call(bm25, "retrieve",
                new Class<?>[] {Long.class, String.class, int.class}, userId, "java", 20);
    }

    /**
     * 设置第一次 Milvus UPSERT 失败、后续成功。
     *
     * @throws Exception 反射配置失败时抛出
     */
    private void failFirstMilvusUpsert() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        Method upsert = milvus.getClass().getMethod("upsert", RagTestSupport.required("QuestionIndexDocument"));
        doAnswer(invocation -> {
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("模拟 Milvus 不可用");
            }
            return null;
        }).when(milvus);
        upsert.invoke(milvus, new Object[] {any()});
    }

    /**
     * 插入一个位于 READY/PUBLIC 官方题库中的题目。
     *
     * @param content 题目内容
     * @return 题目 ID
     */
    private long insertOfficialQuestion(String content) {
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, visibility, status) "
                + "VALUES (?, 'SYSTEM', 'PUBLIC', 'READY')", "bank-" + content);
        long bankId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, question_type, "
                        + "difficulty, owner_type, content_hash, source_type) VALUES (?, ?, 'answer', '[]', '[]', "
                        + "'BASIC', 'MEDIUM', 'SYSTEM', ?, 'ADMIN')",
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
     * @param status 事件状态
     * @param retryCount 已重试次数
     */
    private void insertOutbox(long questionId, String eventType, String status, int retryCount) {
        jdbcTemplate.update("INSERT INTO question_index_outbox(question_id, event_type, content_hash, status, "
                        + "retry_count) VALUES (?, ?, ?, ?, ?)",
                questionId, eventType, "a".repeat(64), status, retryCount);
    }

    /**
     * 提取真实 BM25 结果题目 ID。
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
     * 按外键依赖顺序清理测试数据。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
    }
}
