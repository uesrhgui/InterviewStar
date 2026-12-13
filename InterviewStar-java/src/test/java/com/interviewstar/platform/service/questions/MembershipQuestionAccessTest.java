package com.interviewstar.platform.service.questions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.platform.model.dto.questions.QuestionQuery;
import com.interviewstar.platform.model.entity.questions.QuestionBank;
import com.interviewstar.platform.security.JwtService;
import com.interviewstar.platform.security.UserPrincipal;
import io.milvus.v2.client.MilvusClientV2;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 会员题库与会员题目权限集成测试，验证详情拦截、列表脱敏和 AI 检索过滤。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MembershipQuestionAccessTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册测试数据库、Redis 和 JWT 配置。
     *
     * @param registry Spring 动态属性注册器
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
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private QuestionPermissionService permissionService;

    @Autowired
    private QuestionQueryFacade queryFacade;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private MilvusClientV2 milvusClient;

    /**
     * 清理题库、会员和用户数据。
     */
    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证普通用户不能进入会员题库，会员和管理员可以读取完整内容。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void memberBankRequiresActiveMembershipOrAdministrator() throws Exception {
        long regularId = insertUser("access_regular", "USER", null);
        long memberId = insertUser("access_member", "USER", LocalDateTime.now().plusDays(30));
        long expiredId = insertUser("access_expired", "USER", LocalDateTime.now().minusDays(1));
        long adminId = insertUser("access_admin", "ADMIN", null);
        long memberBankId = insertBank("Member bank", true);
        long questionId = insertQuestion("Member question", "Secret content", "Secret answer", true);
        insertRelation(memberBankId, questionId);

        mockMvc.perform(get("/api/v1/question-banks/{id}/questions", memberBankId)
                        .header("Authorization", bearer(regularId, "access_regular", "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/question/get/vo")
                        .param("id", String.valueOf(questionId))
                        .header("Authorization", bearer(regularId, "access_regular", "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/question-banks/{id}/questions", memberBankId)
                        .header("Authorization", bearer(expiredId, "access_expired", "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        assertThat(permissionService.listIndexableBanks(expiredId))
                .extracting(QuestionBank::getId)
                .doesNotContain(memberBankId);

        for (long[] identity : new long[][]{{memberId, 2L}, {adminId, 3L}}) {
            String account = identity[1] == 2L ? "access_member" : "access_admin";
            String role = identity[1] == 2L ? "USER" : "ADMIN";
            mockMvc.perform(get("/api/v1/question-banks/{id}/questions", memberBankId)
                            .header("Authorization", bearer(identity[0], account, role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.records[0].content").value("Secret content"))
                    .andExpect(jsonPath("$.data.records[0].accessible").value(true));
        }
    }

    /**
     * 验证免费题库中的会员题目只返回摘要，不泄露正文和答案。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void memberQuestionInsideFreeBankIsRedactedForRegularUser() throws Exception {
        long regularId = insertUser("redaction_regular", "USER", null);
        long memberId = insertUser("redaction_member", "USER", LocalDateTime.now().plusDays(30));
        long freeBankId = insertBank("Free bank", false);
        long memberQuestionId = insertQuestion("Locked question", "Locked content", "Locked answer", true);
        insertRelation(freeBankId, memberQuestionId);

        mockMvc.perform(get("/api/v1/question-banks/{id}/questions", freeBankId)
                        .header("Authorization", bearer(regularId, "redaction_regular", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].title").value("Locked question"))
                .andExpect(jsonPath("$.data.records[0].memberOnly").value(true))
                .andExpect(jsonPath("$.data.records[0].accessible").value(false))
                .andExpect(jsonPath("$.data.records[0].content").doesNotExist())
                .andExpect(jsonPath("$.data.records[0].answer").doesNotExist());

        mockMvc.perform(get("/api/v1/question-banks/{id}/questions", freeBankId)
                        .header("Authorization", bearer(memberId, "redaction_member", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].accessible").value(true))
                .andExpect(jsonPath("$.data.records[0].content").value("Locked content"))
                .andExpect(jsonPath("$.data.records[0].answer").value("Locked answer"));
    }

    /**
     * 验证普通用户 AI 检索范围排除会员题库和会员题目，会员可检索完整范围。
     */
    @Test
    void aiRetrievalExcludesMemberContentForRegularUser() {
        long regularId = insertUser("ai_regular", "USER", null);
        long memberId = insertUser("ai_member", "USER", LocalDateTime.now().plusDays(30));
        long freeBankId = insertBank("AI free bank", false);
        long memberBankId = insertBank("AI member bank", true);
        long freeQuestionId = insertQuestion("Free AI question", "public", "public answer", false);
        long lockedQuestionId = insertQuestion("Member AI question", "private", "private answer", true);
        insertRelation(freeBankId, freeQuestionId);
        insertRelation(freeBankId, lockedQuestionId);
        insertRelation(memberBankId, lockedQuestionId);

        assertThat(permissionService.listIndexableBanks(regularId))
                .extracting(QuestionBank::getId)
                .contains(freeBankId)
                .doesNotContain(memberBankId);
        assertThat(permissionService.listIndexableBanks(memberId))
                .extracting(QuestionBank::getId)
                .contains(freeBankId, memberBankId);

        QuestionQuery query = new QuestionQuery();
        query.setBankIds(java.util.List.of(freeBankId));
        query.setPageSize(20);
        assertThat(queryFacade.searchAccessible(regularId, query).getRecords())
                .extracting(dto -> dto.getId())
                .containsExactly(freeQuestionId);
        assertThat(queryFacade.searchAccessible(memberId, query).getRecords())
                .extracting(dto -> dto.getId())
                .contains(freeQuestionId, lockedQuestionId);
    }

    /**
     * 插入测试用户并支持会员到期时间。
     *
     * @param account 账号
     * @param role 角色
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("""
                        INSERT INTO users(username, password_hash, role, status, member_expire_at)
                        VALUES (?, 'hash', ?, 'ENABLED', ?)
                        """,
                account, role, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入官方题库并设置会员标记。
     *
     * @param title 标题
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     */
    private long insertBank(String title, boolean memberOnly) {
        jdbcTemplate.update("""
                        INSERT INTO question_bank(title, owner_type, owner_id, visibility, status, member_only)
                        VALUES (?, 'SYSTEM', NULL, 'PUBLIC', 'READY', ?)
                        """,
                title, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入官方题目并设置会员标记。
     *
     * @param title 标题
     * @param content 正文
     * @param answer 答案
     * @param memberOnly 是否会员专享
     * @return 题目 ID
     */
    private long insertQuestion(String title, String content, String answer, boolean memberOnly) {
        jdbcTemplate.update("""
                        INSERT INTO question(
                            title, content, answer, question_type, difficulty, owner_type,
                            content_hash, source_type, member_only
                        ) VALUES (?, ?, ?, 'BASIC', 'MEDIUM', 'SYSTEM', ?, 'ADMIN', ?)
                        """,
                title, content, answer, "a".repeat(64), memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
    }

    /**
     * 建立题库与题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     */
    private void insertRelation(long bankId, long questionId) {
        jdbcTemplate.update("""
                        INSERT INTO question_bank_question(question_bank_id, question_id)
                        VALUES (?, ?)
                        """,
                bankId, questionId);
    }

    /**
     * 生成 Bearer 请求头。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param role 角色
     * @return Bearer token
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }
}
