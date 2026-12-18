package com.interviewstar.rag.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.interviewstar.rag.config.PlatformProperties;
import io.milvus.v2.client.MilvusClientV2;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 全量索引重建集成测试，验证 MySQL 可见集合、异步状态、失败降级和成功重试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@ActiveProfiles("test")
class IndexRebuildServiceTest {

    @Autowired
    private IndexRebuildService rebuildService;
    @Autowired
    private Bm25IndexManager bm25IndexManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PlatformProperties properties;

    @MockitoBean
    private MilvusQuestionIndex milvusIndex;
    @MockitoBean
    private MilvusClientV2 milvusClient;
    @MockitoBean
    private EmbeddingModel embeddingModel;
    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private RedissonClient redissonClient;

    private RLock lock;
    private boolean originalAutoRebuild;

    /**
     * 准备可重建状态、分布式锁替身与干净事实表。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        bm25IndexManager.replaceAll(List.of());
        reset(milvusIndex, redissonClient);
        originalAutoRebuild = properties.getRag().isAutoRebuild();
        properties.getRag().setAutoRebuild(true);
        lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
    }

    /**
     * 恢复自动重建配置，避免跨测试污染。
     */
    @AfterEach
    void tearDown() {
        properties.getRag().setAutoRebuild(originalAutoRebuild);
    }

    /**
     * 验证重建后的 Milvus 与 BM25 集合和 MySQL 当前可见事实一致，并排除禁用与孤立题目。
     *
     * @throws Exception 异步等待失败时抛出
     */
    @Test
    void rebuildMatchesMysqlVisibleSetAndClearsStaleDocuments() throws Exception {
        long userOne = insertUser();
        long userTwo = insertUser();
        long official = insertQuestion("java official", "SYSTEM", null, "READY");
        long own = insertQuestion("java own", "USER", userOne, "READY");
        long other = insertQuestion("java other", "USER", userTwo, "READY");
        insertQuestion("java disabled", "USER", userOne, "DISABLED");
        insertOrphanOfficialQuestion("java orphan");

        rebuildService.rebuildAsync().get(10, TimeUnit.SECONDS);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QuestionIndexDocument>> captor = ArgumentCaptor.forClass(List.class);
        verify(milvusIndex).replaceAll(captor.capture());
        assertThat(captor.getValue()).extracting(QuestionIndexDocument::getQuestionId)
                .containsExactlyInAnyOrder(official, own, other);
        assertThat(retrieve(userOne)).containsExactlyInAnyOrder(official, own);
        assertThat(retrieve(userTwo)).containsExactlyInAnyOrder(official, other);
        assertThat(retrieve(null)).containsExactly(official);
        assertThat(rebuildService.isRebuilding()).isFalse();
    }

    /**
     * 验证重建失败后保持 INDEX_REBUILDING 降级和既有 BM25，成功重试后恢复。
     *
     * @throws Exception 异步等待失败时抛出
     */
    @Test
    void failedRebuildKeepsDegradationUntilSuccessfulRetry() throws Exception {
        long questionId = insertQuestion("java current", "SYSTEM", null, "READY");
        bm25IndexManager.upsert(QuestionIndexDocument.builder()
                .id("q_999")
                .questionId(999L)
                .title("stale")
                .content("java stale")
                .ownerType("SYSTEM")
                .visibility("PUBLIC")
                .bankIds(List.of(999L))
                .build());
        doThrow(new IllegalStateException("模拟 Milvus 重建失败"))
                .doNothing()
                .when(milvusIndex).replaceAll(any());

        rebuildService.rebuildAsync().get(10, TimeUnit.SECONDS);

        assertThat(rebuildService.isRebuilding()).isTrue();
        assertThat(retrieve(null)).containsExactly(999L);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM question WHERE id = ?",
                Integer.class, questionId)).isEqualTo(1);

        rebuildService.rebuildAsync().get(10, TimeUnit.SECONDS);

        assertThat(rebuildService.isRebuilding()).isFalse();
        assertThat(retrieve(null)).containsExactly(questionId);
    }

    /**
     * 检索真实 BM25 索引。
     *
     * @param userId 用户 ID
     * @return 题目 ID 列表
     */
    private List<Long> retrieve(Long userId) {
        return bm25IndexManager.retrieve(userId, "java", 20).stream()
                .map(QuestionIndexDocument::getQuestionId)
                .toList();
    }

    /**
     * 插入普通测试用户。
     *
     * @return 用户 ID
     */
    private long insertUser() {
        jdbcTemplate.update("INSERT INTO users(role, deleted) VALUES (?, 0)", "USER");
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
        jdbcTemplate.update("INSERT INTO question_bank(owner_type, owner_id, visibility, status, "
                + "member_only, deleted) VALUES (?, ?, ?, ?, 0, 0)",
                ownerType, ownerId, visibility, bankStatus);
        long bankId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, "
                        + "question_type, difficulty, member_only, owner_type, owner_id, content_hash, deleted) "
                        + "VALUES (?, ?, 'answer', '[\"java\"]', '[]', 'BASIC', 'MEDIUM', 0, ?, ?, ?, 0)",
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
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, "
                        + "question_type, difficulty, member_only, owner_type, content_hash, deleted) "
                        + "VALUES (?, ?, 'answer', '[]', '[]', 'BASIC', 'MEDIUM', 0, 'SYSTEM', ?, 0)",
                "title-" + content, content, "a".repeat(64));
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
