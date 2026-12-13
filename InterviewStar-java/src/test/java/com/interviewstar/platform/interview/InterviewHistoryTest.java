package com.interviewstar.platform.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * 面试历史集成测试，验证本人历史列表、筛选、跨用户隐藏和 Markdown 导出。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InterviewHistoryTest {

    private static final String SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar").withUsername("test").withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册测试基础设施。
     *
     * @param registry 动态属性
     */
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> 6379);
        registry.add("spring.data.redis.database", () -> 15);
        registry.add("platform.jwt.secret", () -> SECRET);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private MilvusClientV2 milvusClient;

    private long ownerId;
    private long strangerId;
    private long completedId;
    private long terminatedId;

    /**
     * 创建两个用户的会话、报告和题目事实。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        ownerId = insertUser("history_owner");
        strangerId = insertUser("history_stranger");
        completedId = insertSession(ownerId, "Java 后端工程师", "COMPLETED", LocalDateTime.now().minusDays(1));
        insertReport(completedId, 82, "B");
        insertQuestion(completedId, 1, "请解释 AQS", "AQS 使用同步队列", 80);
        insertQuestion(completedId, 2, "HashMap 原理", "数组链表红黑树", 84);
        terminatedId = insertSession(ownerId, "前端工程师", "TERMINATED", LocalDateTime.now().minusDays(8));
        insertReport(terminatedId, 55, "C");
        long strangerSession = insertSession(strangerId, "他人岗位", "COMPLETED", LocalDateTime.now());
        insertReport(strangerSession, 90, "A");
    }

    /**
     * 验证列表只返回本人记录，并包含岗位、状态、总分、题数和时间。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void listsOnlyOwnedHistoryWithSummaryFields() throws Exception {
        mockMvc.perform(get("/api/v1/interviews").header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].position").exists())
                .andExpect(jsonPath("$.data.records[0].status").exists())
                .andExpect(jsonPath("$.data.records[0].overallScore").exists())
                .andExpect(jsonPath("$.data.records[0].questionCount").exists())
                .andExpect(jsonPath("$.data.records[0].userId").doesNotExist());
        assertThat(jdbcTemplate.queryForList("SELECT position FROM interview_session", String.class))
                .contains("Java 后端工程师", "前端工程师");
    }

    /**
     * 验证岗位关键词、状态和时间范围筛选生效。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void filtersHistoryByPositionStatusAndDateRange() throws Exception {
        mockMvc.perform(get("/api/v1/interviews")
                        .param("position", "Java")
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].position").value("Java 后端工程师"));

        mockMvc.perform(get("/api/v1/interviews")
                        .param("status", "TERMINATED")
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].status").value("TERMINATED"));

        mockMvc.perform(get("/api/v1/interviews")
                        .param("startDate", LocalDateTime.now().minusDays(2).toLocalDate().toString())
                        .param("endDate", LocalDateTime.now().toLocalDate().toString())
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

    /**
     * 验证导出返回 Markdown 附件，包含报告与逐题快照，且他人无法导出。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void exportsOwnedInterviewAsMarkdownAndHidesFromOthers() throws Exception {
        mockMvc.perform(get("/api/v1/interviews/{id}/export", completedId)
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("面试报告")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Java 后端工程师")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("请解释 AQS")));

        mockMvc.perform(get("/api/v1/interviews/{id}/export", completedId)
                        .header("Authorization", bearer(strangerId, "history_stranger")))
                .andExpect(status().isNotFound());
    }

    /**
     * 创建测试用户。
     *
     * @param account 账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) VALUES (?, 'hash', 'USER', 'ENABLED')",
                account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 创建测试会话。
     *
     * @param userId 用户 ID
     * @param position 岗位
     * @param status 状态
     * @param createdAt 创建时间
     * @return 面试 ID
     */
    private long insertSession(long userId, String position, String status, LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO interview_session(user_id,jd_text,resume_text,position,status,created_at,"
                + "finished_at) VALUES (?, 'JD', '简历', ?, ?, ?, ?)",
                userId, position, status, createdAt, createdAt.plusMinutes(30));
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM interview_session", Long.class);
    }

    /**
     * 创建测试报告。
     *
     * @param interviewId 面试 ID
     * @param score 总分
     * @param level 等级
     */
    private void insertReport(long interviewId, int score, String level) {
        jdbcTemplate.update("INSERT INTO interview_report(interview_id,overall_score,overall_level,"
                        + "dimension_score_json,strengths_json,weaknesses_json,report_json,review_plan_json) "
                        + "VALUES (?, ?, ?, '{\"基础知识\":80}', '[\"基础扎实\"]', '[\"并发深度\"]', "
                        + "'{\"summary\":\"整体良好\"}', '{\"study_plan\":[]}')",
                interviewId, score, level);
    }

    /**
     * 创建测试题目快照。
     *
     * @param interviewId 面试 ID
     * @param number 题号
     * @param content 题目
     * @param answer 回答
     * @param score 分数
     */
    private void insertQuestion(long interviewId, int number, String content, String answer, int score) {
        jdbcTemplate.update("INSERT INTO interview_question(interview_id,question_no,source_type,question_snapshot,"
                        + "type,difficulty,user_answer,score,score_status,feedback) VALUES (?, ?, 'LLM', ?, "
                        + "'BASIC', 'MEDIUM', ?, ?, 'SCORED', '回答完整')",
                interviewId, number, content, answer, score);
    }

    /**
     * 生成 Bearer token。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @return 请求头
     */
    private String bearer(long userId, String account) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, "USER"));
    }

    /**
     * 按外键顺序清理数据。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
    }
}
