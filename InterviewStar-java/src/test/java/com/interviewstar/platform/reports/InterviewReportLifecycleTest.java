package com.interviewstar.platform.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.platform.interview.service.InterviewService;
import com.interviewstar.platform.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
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
import org.springframework.context.ApplicationContext;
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
 * 当次报告与数据生命周期集成测试，验证报告权限、主动删除和保留期清理。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InterviewReportLifecycleTest {

    private static final String SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar").withUsername("test").withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册独立测试基础设施。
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
    @Autowired
    private InterviewService interviewService;
    @Autowired
    private InterviewSessionMapper sessionMapper;
    @Autowired
    private InterviewQuestionMapper questionMapper;
    @Autowired
    private ApplicationContext applicationContext;

    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private MilvusClientV2 milvusClient;

    private long ownerId;
    private long strangerId;
    private long interviewId;

    /**
     * 创建用户、会话、报告和题目事实。
     */
    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
        ownerId = insertUser("report_owner");
        strangerId = insertUser("report_stranger");
        interviewId = insertSession(ownerId, LocalDateTime.now().plusDays(180));
        insertReport(interviewId);
        insertQuestion(interviewId);
    }

    /**
     * 验证所有者可读取当次报告，其他用户返回 404。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void reportIsOnlyVisibleToOwner() throws Exception {
        mockMvc.perform(get("/api/v1/interviews/{id}/report", interviewId)
                        .header("Authorization", bearer(strangerId, "report_stranger")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/interviews/{id}/report", interviewId)
                        .header("Authorization", bearer(ownerId, "report_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(75))
                .andExpect(jsonPath("$.data.overallLevel").value("B"));
    }

    /**
     * 验证主动删除后会话不可见、报告逻辑删除、题目回答事实被物理清除。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void ownerCanDeleteCurrentInterviewAndItsAnswers() throws Exception {
        mockMvc.perform(delete("/api/v1/interviews/{id}", interviewId)
                        .header("Authorization", bearer(ownerId, "report_owner")))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM interview_session WHERE id = ?",
                Integer.class, interviewId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM interview_report WHERE interview_id = ?",
                Integer.class, interviewId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_question WHERE interview_id = ?",
                Integer.class, interviewId)).isZero();
        mockMvc.perform(get("/api/v1/interviews/{id}", interviewId)
                        .header("Authorization", bearer(ownerId, "report_owner")))
                .andExpect(status().isNotFound());
    }

    /**
     * 验证 180 天到期只清理 JD/简历/画像原文，未到期报告保留。
     *
     * @throws Exception 反射调用失败时抛出
     */
    @Test
    void retentionClearsOriginalJdAndResumeAtOneHundredEightyDays() throws Exception {
        jdbcTemplate.update("UPDATE interview_session SET retention_expires_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(1), interviewId);

        cleanupExpired();

        assertThat(jdbcTemplate.queryForObject("SELECT jd_text FROM interview_session WHERE id = ?",
                String.class, interviewId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT resume_text FROM interview_session WHERE id = ?",
                String.class, interviewId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM interview_report WHERE interview_id = ?",
                Integer.class, interviewId)).isZero();
    }

    /**
     * 验证 365 天到期报告和题目快照被删除，会话不可再提供历史结果。
     *
     * @throws Exception 反射调用失败时抛出
     */
    @Test
    void retentionDeletesReportAndQuestionSnapshotsAfterThreeHundredSixtyFiveDays() throws Exception {
        jdbcTemplate.update("UPDATE interview_report SET created_at = ? WHERE interview_id = ?",
                LocalDateTime.now().minusDays(366), interviewId);

        cleanupExpired();

        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM interview_report WHERE interview_id = ?",
                Integer.class, interviewId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_question WHERE interview_id = ?",
                Integer.class, interviewId)).isZero();
    }

    /**
     * 调用保留期清理任务。
     *
     * @throws Exception 反射创建或调用失败时抛出
     */
    private void cleanupExpired() throws Exception {
        Class<?> type = Class.forName("com.interviewstar.platform.service.reports.InterviewRetentionJob");
        Class<?> reportMapperType = Class.forName(
                "com.interviewstar.platform.mapper.reports.InterviewReportMapper");
        Object reportMapper = applicationContext.getBean(reportMapperType);
        Object job = type.getConstructor(InterviewSessionMapper.class, reportMapperType,
                InterviewQuestionMapper.class).newInstance(sessionMapper, reportMapper, questionMapper);
        job.getClass().getMethod("cleanupExpired").invoke(job);
    }

    /**
     * 插入面试会话。
     *
     * @param userId 用户 ID
     * @param retention 到期时间
     * @return 面试 ID
     */
    private long insertSession(long userId, LocalDateTime retention) {
        jdbcTemplate.update("INSERT INTO interview_session(user_id,jd_text,resume_text,status,retention_expires_at) "
                + "VALUES (?, '敏感 JD', '敏感简历', 'COMPLETED', ?)", userId, retention);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM interview_session", Long.class);
    }

    /**
     * 插入报告。
     *
     * @param id 面试 ID
     */
    private void insertReport(long id) {
        jdbcTemplate.update("INSERT INTO interview_report(interview_id,overall_score,overall_level,report_json,"
                + "review_plan_json) VALUES (?, 75, 'B', '{\"overall_score\":75}', '{\"resources\":[]}')", id);
    }

    /**
     * 插入带用户回答的题目快照。
     *
     * @param id 面试 ID
     */
    private void insertQuestion(long id) {
        jdbcTemplate.update("INSERT INTO interview_question(interview_id,question_no,source_type,question_snapshot,"
                + "type,difficulty,user_answer,score_status) VALUES (?, 1, 'LLM', '题目', 'BASIC', 'MEDIUM', "
                + "'用户回答', 'SCORED')", id);
    }

    /**
     * 插入用户。
     *
     * @param account 账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) "
                + "VALUES (?, 'hash', 'USER', 'ENABLED')", account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 生成用户 Bearer token。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @return token
     */
    private String bearer(long userId, String account) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, "USER"));
    }
}
