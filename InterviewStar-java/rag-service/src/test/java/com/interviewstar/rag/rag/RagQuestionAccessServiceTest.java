package com.interviewstar.rag.rag;

import static org.assertj.core.api.Assertions.assertThat;

import io.milvus.v2.client.MilvusClientV2;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * RAG 权限复核集成测试，使用 H2 共享事实表验证官方、个人与会员范围与核心门面一致。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@ActiveProfiles("test")
class RagQuestionAccessServiceTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private RagQuestionAccessService accessService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private MilvusClientV2 milvusClient;
    @MockitoBean
    private EmbeddingModel embeddingModel;
    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private RedissonClient redissonClient;

    private long nonMember;
    private long activeMember;
    private long expiredMember;
    private long admin;
    private long otherUser;
    private long officialFreeQuestion;
    private long officialMemberOnlyQuestion;
    private long officialMemberBankQuestion;
    private long draftBankQuestion;
    private long ownQuestion;
    private long disabledOwnBankQuestion;
    private long otherUserQuestion;

    /**
     * 清理共享表并准备覆盖所有权限分支的事实数据。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        nonMember = insertUser("USER", null);
        activeMember = insertUser("USER", now.plusDays(3));
        expiredMember = insertUser("USER", now.minusDays(1));
        admin = insertUser("ADMIN", null);
        otherUser = insertUser("USER", null);

        long freeBank = insertBank("SYSTEM", null, "PUBLIC", "READY", false);
        long memberBank = insertBank("SYSTEM", null, "PUBLIC", "READY", true);
        long draftBank = insertBank("SYSTEM", null, "PUBLIC", "DRAFT", false);
        long ownBank = insertBank("USER", nonMember, "PRIVATE", "READY", false);
        long disabledOwnBank = insertBank("USER", nonMember, "PRIVATE", "DISABLED", false);
        long otherBank = insertBank("USER", otherUser, "PRIVATE", "READY", false);

        officialFreeQuestion = insertQuestion("SYSTEM", null, false, "java free official");
        officialMemberOnlyQuestion = insertQuestion("SYSTEM", null, true, "java member only question");
        officialMemberBankQuestion = insertQuestion("SYSTEM", null, false, "java member bank question");
        draftBankQuestion = insertQuestion("SYSTEM", null, false, "java draft bank question");
        ownQuestion = insertQuestion("USER", nonMember, false, "java own question");
        disabledOwnBankQuestion = insertQuestion("USER", nonMember, false, "java disabled bank question");
        otherUserQuestion = insertQuestion("USER", otherUser, false, "java other user question");

        insertRelation(freeBank, officialFreeQuestion);
        insertRelation(freeBank, officialMemberOnlyQuestion);
        insertRelation(memberBank, officialMemberBankQuestion);
        insertRelation(draftBank, draftBankQuestion);
        insertRelation(ownBank, ownQuestion);
        insertRelation(disabledOwnBank, disabledOwnBankQuestion);
        insertRelation(otherBank, otherUserQuestion);
    }

    /**
     * 验证非会员和匿名用户只可见免费官方题及本人非禁用题库题目。
     */
    @Test
    void nonMemberAndAnonymousOnlyAccessFreeOfficialAndOwnQuestions() {
        List<Long> ids = List.of(
                officialFreeQuestion,
                officialMemberOnlyQuestion,
                officialMemberBankQuestion,
                draftBankQuestion,
                ownQuestion,
                disabledOwnBankQuestion,
                otherUserQuestion);

        Map<Long, List<Long>> nonMemberResult = accessService.findAccessibleQuestionBanks(nonMember, ids);
        Map<Long, List<Long>> anonymousResult = accessService.findAccessibleQuestionBanks(null, ids);

        assertThat(nonMemberResult.keySet()).containsExactlyInAnyOrder(officialFreeQuestion, ownQuestion);
        assertThat(anonymousResult.keySet()).containsExactly(officialFreeQuestion);
    }

    /**
     * 验证有效会员与管理员可见会员题库和会员题目，但仍不能读取他人个人题目。
     */
    @Test
    void memberAndAdminAccessMemberContentWithoutCrossUserLeak() {
        List<Long> ids = List.of(
                officialFreeQuestion,
                officialMemberOnlyQuestion,
                officialMemberBankQuestion,
                draftBankQuestion,
                ownQuestion,
                disabledOwnBankQuestion,
                otherUserQuestion);

        Map<Long, List<Long>> activeMemberResult = accessService.findAccessibleQuestionBanks(activeMember, ids);
        Map<Long, List<Long>> adminResult = accessService.findAccessibleQuestionBanks(admin, ids);
        Map<Long, List<Long>> expiredResult = accessService.findAccessibleQuestionBanks(expiredMember, ids);

        assertThat(activeMemberResult.keySet()).containsExactlyInAnyOrder(
                officialFreeQuestion, officialMemberOnlyQuestion, officialMemberBankQuestion);
        assertThat(adminResult.keySet()).containsExactlyInAnyOrder(
                officialFreeQuestion, officialMemberOnlyQuestion, officialMemberBankQuestion);
        assertThat(expiredResult.keySet()).containsExactly(officialFreeQuestion);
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

    /**
     * 插入测试用户。
     *
     * @param role 角色
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String role, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(role, member_expire_at, deleted) VALUES (?, ?, 0)",
                role, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入测试题库。
     *
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param visibility 可见性
     * @param status 状态
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     */
    private long insertBank(String ownerType, Long ownerId, String visibility,
                            String status, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question_bank(owner_type, owner_id, visibility, status, "
                        + "member_only, deleted) VALUES (?, ?, ?, ?, ?, 0)",
                ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入测试题目。
     *
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param memberOnly 是否会员专享
     * @param content 题目正文
     * @return 题目 ID
     */
    private long insertQuestion(String ownerType, Long ownerId, boolean memberOnly, String content) {
        jdbcTemplate.update("INSERT INTO question(title, content, answer, tags_json, skills_json, "
                        + "question_type, difficulty, member_only, owner_type, owner_id, content_hash, deleted) "
                        + "VALUES (?, ?, 'answer', '[]', '[]', 'BASIC', 'MEDIUM', ?, ?, ?, ?, 0)",
                "title-" + content, content, memberOnly, ownerType, ownerId, "a".repeat(64));
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
    }

    /**
     * 插入题库题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     */
    private void insertRelation(long bankId, long questionId) {
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id, question_id) VALUES (?, ?)",
                bankId, questionId);
    }
}
