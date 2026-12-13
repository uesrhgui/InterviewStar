package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.mapper.questions.QuestionBankMapper;
import com.interviewstar.platform.mapper.questions.QuestionBankQuestionMapper;
import com.interviewstar.platform.mapper.questions.QuestionMapper;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.vector.request.UpsertReq;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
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
 * 全量索引重建集成测试，验证 MySQL 可见集合、异步状态、故障降级与事实数据不受影响。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class IndexRebuildServiceTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册独立测试基础设施。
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
    private QuestionMapper questionMapper;
    @Autowired
    private QuestionBankMapper bankMapper;
    @Autowired
    private QuestionBankQuestionMapper relationMapper;

    @MockitoBean
    private MilvusClientV2 milvusClient;
    @MockitoBean
    private EmbeddingModel embeddingModel;

    private Object milvus;
    private Object bm25;
    private Object rebuildService;
    private ExecutorService executor;

    /**
     * 创建真实重建服务、真实 BM25 和单线程异步执行器。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        cleanDatabase();
        milvus = mock(RagTestSupport.required("MilvusQuestionIndex"));
        bm25 = RagTestSupport.construct("Bm25IndexManager");
        RedissonClient redisson = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(redisson.getLock(anyString())).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        executor = Executors.newSingleThreadExecutor();
        rebuildService = RagTestSupport.construct("IndexRebuildService", new Class<?>[] {
                QuestionMapper.class, QuestionBankMapper.class, QuestionBankQuestionMapper.class,
                RagTestSupport.required("MilvusQuestionIndex"), RagTestSupport.required("Bm25IndexManager"),
                RedissonClient.class, ExecutorService.class, PlatformProperties.class,
                com.interviewstar.platform.metrics.PlatformMetrics.class
        }, questionMapper, bankMapper, relationMapper, milvus, bm25, redisson, executor,
                new PlatformProperties(), metrics());
    }

    /**
     * 关闭测试执行器并清理数据。
     *
     * @throws InterruptedException 线程等待中断时抛出
     */
    @AfterEach
    void tearDown() throws InterruptedException {
        if (executor != null) {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
        cleanDatabase();
    }

    /**
     * 验证全量重建后官方与个人 BM25 集合和 MySQL 当前可见事实一致，并清除历史残留。
     */
    @Test
    void rebuildMatchesMysqlVisibleSetAndClearsStaleDocuments() throws Exception {
        long userOne = insertUser("rag_owner_one");
        long userTwo = insertUser("rag_owner_two");
        long official = insertQuestion("java official", "SYSTEM", null, "READY");
        long own = insertQuestion("java own", "USER", userOne, "READY");
        long other = insertQuestion("java other", "USER", userTwo, "READY");
        insertQuestion("java disabled", "USER", userOne, "DISABLED");
        insertOrphanOfficialQuestion("java orphan");
        upsert(RagTestSupport.document(999, "SYSTEM", null, List.of(999L), "java stale"));

        rebuild().get(10, TimeUnit.SECONDS);

        assertThat(ids(retrieve(userOne))).containsExactlyInAnyOrder(official, own);
        assertThat(ids(retrieve(userTwo))).containsExactlyInAnyOrder(official, other);
        assertThat(ids(retrieve(null))).containsExactly(official);
        assertThat(isRebuilding()).isFalse();
    }

    /**
     * 验证重建在独立线程异步执行，执行期间状态可查询，结束后可靠复位。
     */
    @Test
    void rebuildRunsAsynchronouslyAndExposesRebuildingState() throws Exception {
        insertQuestion("java async", "SYSTEM", null, "READY");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        blockMilvusReplaceAll(entered, release, false);

        CompletableFuture<Void> future = rebuild();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(future).isNotDone();
        assertThat(isRebuilding()).isTrue();

        release.countDown();
        future.get(10, TimeUnit.SECONDS);
        assertThat(isRebuilding()).isFalse();
        assertThat(ids(retrieve(null))).hasSize(1);
    }

    /**
     * 验证 Milvus 重建失败不会删除 MySQL 事实或破坏既有 BM25 可用索引，并清除重建中状态。
     */
    @Test
    void failedRebuildKeepsMysqlFactsAndExistingBm25Index() throws Exception {
        long questionId = insertQuestion("java current", "SYSTEM", null, "READY");
        upsert(RagTestSupport.document(999, "SYSTEM", null, List.of(999L), "java existing"));
        blockMilvusReplaceAll(new CountDownLatch(0), new CountDownLatch(0), true);

        CompletableFuture<Void> future = rebuild();
        future.get(10, TimeUnit.SECONDS);

        assertThat(isRebuilding()).isTrue();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM question WHERE id = ?",
                Integer.class, questionId)).isEqualTo(1);
        assertThat(ids(retrieve(null))).containsExactly(999L);
    }

    /**
     * 验证真实 replaceAll 已 drop 并写入首批后失败时保持明确降级，成功重试前不暴露部分索引。
     */
    @Test
    void partialRebuildFailureKeepsExplicitDegradationUntilSuccessfulRetry() throws Exception {
        for (int i = 0; i < 11; i++) {
            insertQuestion("java batch " + i, "SYSTEM", null, "READY");
        }
        when(embeddingModel.embed(anyString())).thenReturn(new float[1024]);
        MilvusClientV2 realClient = mock(MilvusClientV2.class);
        when(realClient.hasCollection(any())).thenReturn(true);
        java.util.concurrent.atomic.AtomicInteger batches = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(invocation -> {
            if (batches.incrementAndGet() == 2) {
                throw new IllegalStateException("模拟第二批写入失败");
            }
            return null;
        }).when(realClient).upsert(any(UpsertReq.class));
        Object realIndex = new MilvusQuestionIndex(realClient, embeddingModel);
        RedissonClient redisson = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(redisson.getLock(anyString())).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        rebuildService = RagTestSupport.construct("IndexRebuildService", new Class<?>[] {
                QuestionMapper.class, QuestionBankMapper.class, QuestionBankQuestionMapper.class,
                MilvusQuestionIndex.class, Bm25IndexManager.class, RedissonClient.class,
                ExecutorService.class, PlatformProperties.class,
                com.interviewstar.platform.metrics.PlatformMetrics.class
        }, questionMapper, bankMapper, relationMapper, realIndex, bm25, redisson, executor,
                new PlatformProperties(), metrics());

        rebuild().get(10, TimeUnit.SECONDS);

        verify(realClient).dropCollection(any());
        verify(realClient, times(2)).upsert(any(UpsertReq.class));
        assertThat(isRebuilding()).isTrue();

        doAnswer(invocation -> null).when(realClient).upsert(any(UpsertReq.class));
        rebuild().get(10, TimeUnit.SECONDS);

        assertThat(isRebuilding()).isFalse();
        assertThat(retrieve(null)).hasSize(11);
    }

    /**
     * 调用异步重建方法。
     *
     * @return 异步执行结果
     * @throws Exception 反射调用失败时抛出
     */
    @SuppressWarnings("unchecked")
    private CompletableFuture<Void> rebuild() throws Exception {
        return (CompletableFuture<Void>) RagTestSupport.call(rebuildService, "rebuildAsync", new Class<?>[0]);
    }

    /**
     * 查询重建状态。
     *
     * @return 是否正在重建
     * @throws Exception 反射调用失败时抛出
     */
    private boolean isRebuilding() throws Exception {
        return (Boolean) RagTestSupport.call(rebuildService, "isRebuilding", new Class<?>[0]);
    }

    /**
     * 检索真实 BM25 索引。
     *
     * @param userId 用户 ID
     * @return 检索结果
     * @throws Exception 反射调用失败时抛出
     */
    private List<?> retrieve(Long userId) throws Exception {
        return (List<?>) RagTestSupport.call(bm25, "retrieve",
                new Class<?>[] {Long.class, String.class, int.class}, userId, "java", 20);
    }

    /**
     * 向真实 BM25 写入测试文档。
     *
     * @param document 文档
     * @throws Exception 反射调用失败时抛出
     */
    private void upsert(Object document) throws Exception {
        RagTestSupport.call(bm25, "upsert",
                new Class<?>[] {RagTestSupport.required("QuestionIndexDocument")}, document);
    }

    /**
     * 配置 Milvus 全量替换阻塞或失败，以观察真实异步状态。
     *
     * @param entered 进入外部调用闩锁
     * @param release 释放外部调用闩锁
     * @param fail 是否抛出故障
     * @throws Exception 反射配置失败时抛出
     */
    private void blockMilvusReplaceAll(CountDownLatch entered, CountDownLatch release, boolean fail) throws Exception {
        Method replaceAll = milvus.getClass().getMethod("replaceAll", List.class);
        doAnswer(invocation -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("重建测试等待超时");
            }
            if (fail) {
                throw new IllegalStateException("模拟 Milvus 重建失败");
            }
            return null;
        }).when(milvus);
        replaceAll.invoke(milvus, new Object[] {any()});
    }

    /**
     * 创建使用独立注册表的真实指标组件。
     *
     * @return 指标组件
     */
    private static com.interviewstar.platform.metrics.PlatformMetrics metrics() {
        return new com.interviewstar.platform.metrics.PlatformMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
    }

    /**
     * 插入普通测试用户。
     *
     * @param account 账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username, password_hash, role, status) VALUES (?, 'hash', 'USER', 'ENABLED')",
                account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入题目、指定状态题库及关系。
     *
     * @param content 题目内容
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param bankStatus 题库状态
     * @return 题目 ID
     */
    private long insertQuestion(String content, String ownerType, Long ownerId, String bankStatus) {
        String visibility = "SYSTEM".equals(ownerType) ? "PUBLIC" : "PRIVATE";
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, owner_id, visibility, status) "
                + "VALUES (?, ?, ?, ?, ?)", "bank-" + content, ownerType, ownerId, visibility, bankStatus);
        long bankId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, question_type, "
                        + "difficulty, owner_type, owner_id, content_hash, source_type) "
                        + "VALUES (?, ?, 'answer', '[]', '[]', 'BASIC', 'MEDIUM', ?, ?, ?, 'ADMIN')",
                "title-" + content, content, ownerType, ownerId, "a".repeat(64));
        long questionId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id, question_id) VALUES (?, ?)",
                bankId, questionId);
        return questionId;
    }

    /**
     * 插入没有题库关系的旧孤立官方题，验证其不会进入 AI 索引。
     *
     * @param content 题目内容
     */
    private void insertOrphanOfficialQuestion(String content) {
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, question_type, "
                + "difficulty, owner_type, content_hash, source_type) VALUES (?, ?, 'answer', '[]', '[]', "
                + "'BASIC', 'MEDIUM', 'SYSTEM', ?, 'LEGACY')", content, content, "a".repeat(64));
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
