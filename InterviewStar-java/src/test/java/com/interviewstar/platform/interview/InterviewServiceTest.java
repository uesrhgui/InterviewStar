package com.interviewstar.platform.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.interview.service.InterviewService;
import com.interviewstar.platform.security.JwtService;
import com.interviewstar.platform.security.UserPrincipal;
import io.milvus.v2.client.MilvusClientV2;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
 * 面试会话 REST 集成测试，验证创建、当次查询、跨用户隐藏、题库范围和月度配额。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InterviewServiceTest {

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
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private InterviewService interviewService;

    @MockitoBean
    private ChatModel chatModel;
    @MockitoBean
    private MilvusClientV2 milvusClient;

    /**
     * 清理面试和题库数据并确认新接口实现类型存在。
     */
    @BeforeEach
    void setUp() {
        cleanDatabase();
        for (String type : java.util.List.of(
                "com.interviewstar.platform.interview.handler.InterviewController",
                "com.interviewstar.platform.interview.service.InterviewService",
                "com.interviewstar.platform.interview.loader.InterviewInputLoader")) {
            try {
                Class.forName(type);
            } catch (ClassNotFoundException exception) {
                Assertions.fail("缺少待实现的 Phase 7 类型: " + type, exception);
            }
        }
    }

    /**
     * 验证创建后完整事实入库，当次会话与空题目列表可查，响应不泄露原始 JD/简历。
     */
    @Test
    void createAndGetOwnedInterviewPersistsFactsWithoutSensitiveResponse() throws Exception {
        long userId = insertUser("interview_owner", "USER");
        long bankId = insertBank("Official bank", "SYSTEM", null, "READY");

        String id = create(userId, "interview_owner", "JD 文本", "简历文本", bankId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn().getResponse().getContentAsString();
        long interviewId = objectMapper.readTree(id).path("data").asLong();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM interview_session WHERE id = ?", String.class, interviewId)).isEqualTo("INIT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT jd_text FROM interview_session WHERE id = ?", String.class, interviewId)).isEqualTo("JD 文本");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retention_expires_at FROM interview_session WHERE id = ?",
                java.time.LocalDateTime.class, interviewId)).isNotNull();

        mockMvc.perform(get("/api/v1/interviews/{id}", interviewId)
                        .header("Authorization", bearer(userId, "interview_owner", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INIT"))
                .andExpect(jsonPath("$.data.jd").doesNotExist())
                .andExpect(jsonPath("$.data.resume").doesNotExist());
        mockMvc.perform(get("/api/v1/interviews/{id}/questions", interviewId)
                        .header("Authorization", bearer(userId, "interview_owner", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    /**
     * 验证其他用户查询会话、题目或申请票据均返回 404。
     */
    @Test
    void otherUserSessionQuestionsAndTicketReturnNotFound() throws Exception {
        long ownerId = insertUser("session_owner", "USER");
        long strangerId = insertUser("session_stranger", "USER");
        long interviewId = createInterview(ownerId, "session_owner");

        for (String path : java.util.List.of(
                "/api/v1/interviews/" + interviewId,
                "/api/v1/interviews/" + interviewId + "/questions")) {
            mockMvc.perform(get(path).header("Authorization", bearer(strangerId, "session_stranger", "USER")))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(post("/api/v1/interviews/{id}/ws-ticket", interviewId)
                        .header("Authorization", bearer(strangerId, "session_stranger", "USER")))
                .andExpect(status().isNotFound());
    }

    /**
     * 验证普通用户每月最多创建一场，第二场返回 429 且不写入新记录。
     */
    @Test
    void regularUserMonthlyInterviewQuotaIsOne() throws Exception {
        long userId = insertUser("quota_user", "USER");
        create(userId, "quota_user", "JD1", "Resume1", null).andExpect(status().isOk());
        create(userId, "quota_user", "JD2", "Resume2", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE user_id = ?", Integer.class, userId)).isEqualTo(1);
    }

    /**
     * 验证有效会员每月最多创建三场，第四场返回 429。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void memberMonthlyInterviewQuotaIsThree() throws Exception {
        long userId = insertMemberUser("member_quota", "USER", 20);
        for (int i = 0; i < 3; i++) {
            create(userId, "member_quota", "JD" + i, "Resume" + i, null).andExpect(status().isOk());
        }
        create(userId, "member_quota", "JD4", "Resume4", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));
    }

    /**
     * 验证管理员不消费月度额度，可以连续创建超过会员上限的面试。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void administratorHasUnlimitedMonthlyInterviews() throws Exception {
        long adminId = insertUser("quota_admin", "ADMIN");
        for (int i = 0; i < 5; i++) {
            create(adminId, "quota_admin", "ADMIN-JD" + i, "ADMIN-Resume" + i, null)
                    .andExpect(status().isOk());
        }
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_quota_usage WHERE user_id = ?", Integer.class, adminId)).isZero();
    }

    /**
     * 验证十个同时创建请求对普通用户只能成功一场，事务与行锁不能突破月额度。
     *
     * @throws Exception 并发执行失败时抛出
     */
    @Test
    void concurrentMonthlyQuotaCannotExceedLimit() throws Exception {
        long userId = insertUser("concurrent_quota", "USER");
        int attempts = 10;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(attempts);
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(attempts);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<Long>> futures = new java.util.ArrayList<>();
        try {
            for (int i = 0; i < attempts; i++) {
                int sequence = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    com.interviewstar.platform.interview.model.InterviewCreateRequest request =
                            new com.interviewstar.platform.interview.model.InterviewCreateRequest();
                    request.setJd("JD" + sequence);
                    request.setResume("Resume" + sequence);
                    return interviewService.create(userId, request);
                }));
            }
            assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int success = 0;
            int rejected = 0;
            for (java.util.concurrent.Future<Long> future : futures) {
                try {
                    future.get(15, java.util.concurrent.TimeUnit.SECONDS);
                    success++;
                } catch (java.util.concurrent.ExecutionException exception) {
                    assertThat(exception.getCause()).isInstanceOf(com.interviewstar.platform.common.exception.BusinessException.class);
                    com.interviewstar.platform.common.exception.BusinessException business =
                            (com.interviewstar.platform.common.exception.BusinessException) exception.getCause();
                    assertThat(business.getCode()).isEqualTo(42901);
                    rejected++;
                }
            }
            assertThat(success).isEqualTo(1);
            assertThat(rejected).isEqualTo(9);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM interview_session WHERE user_id = ?", Integer.class, userId)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 验证用户删除已创建面试不会返还当月额度。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void deletingInterviewDoesNotRestoreMonthlyQuota() throws Exception {
        long userId = insertUser("delete_quota", "USER");
        String response = create(userId, "delete_quota", "JD", "Resume", null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long interviewId = objectMapper.readTree(response).path("data").asLong();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/interviews/{id}", interviewId)
                        .header("Authorization", bearer(userId, "delete_quota", "USER")))
                .andExpect(status().isOk());
        create(userId, "delete_quota", "JD2", "Resume2", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT used_count FROM interview_quota_usage WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(1);
    }

    /**
     * 验证不能选择他人私有题库发起面试。
     */
    @Test
    void otherUsersPrivateBankCannotBeSelected() throws Exception {
        long ownerId = insertUser("bank_owner_interview", "USER");
        long userId = insertUser("bank_stranger_interview", "USER");
        long privateBank = insertBank("Private bank", "USER", ownerId, "READY");

        create(userId, "bank_stranger_interview", "JD", "Resume", privateBank)
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_session", Integer.class)).isZero();
    }

    /**
     * 验证空白 JD 或简历返回 400。
     */
    @Test
    void blankInputsAreRejected() throws Exception {
        long userId = insertUser("blank_interview", "USER");
        create(userId, "blank_interview", " ", "Resume", null).andExpect(status().isBadRequest());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_session", Integer.class)).isZero();
    }

    /**
     * 创建面试并返回请求动作。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param jd JD 文本
     * @param resume 简历文本
     * @param bankId 可选题库
     * @return 请求动作
     * @throws Exception JSON 序列化失败时抛出
     */
    private org.springframework.test.web.servlet.ResultActions create(
            long userId, String account, String jd, String resume, Long bankId) throws Exception {
        var request = objectMapper.createObjectNode();
        request.put("jd", jd);
        request.put("resume", resume);
        if (bankId != null) {
            request.putArray("selectedBankIds").add(bankId);
        }
        return mockMvc.perform(post("/api/v1/interviews")
                .header("Authorization", bearer(userId, account, "USER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(request.toString()));
    }

    /**
     * 创建一场面试并读取 ID。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @return 面试 ID
     * @throws Exception 请求或解析失败时抛出
     */
    private long createInterview(long userId, String account) throws Exception {
        String response = create(userId, account, "JD", "Resume", null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").asLong();
    }

    /**
     * 插入有效用户。
     *
     * @param account 账号
     * @param role 角色
     * @return 用户 ID
     */
    private long insertUser(String account, String role) {
        jdbcTemplate.update("INSERT INTO users(username, password_hash, role, status) VALUES (?, 'hash', ?, 'ENABLED')",
                account, role);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入有效期指定天数的会员用户。
     *
     * @param account 账号
     * @param role 角色
     * @param days 会员有效天数
     * @return 用户 ID
     */
    private long insertMemberUser(String account, String role, int days) {
        jdbcTemplate.update("""
                        INSERT INTO users(username, password_hash, role, status, member_expire_at)
                        VALUES (?, 'hash', ?, 'ENABLED', DATE_ADD(NOW(), INTERVAL ? DAY))
                        """,
                account, role, days);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入指定状态和归属的题库。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者
     * @param status 状态
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId, String status) {
        jdbcTemplate.update("INSERT INTO question_bank(title, owner_type, owner_id, visibility, status) "
                        + "VALUES (?, ?, ?, ?, ?)", title, ownerType, ownerId,
                "SYSTEM".equals(ownerType) ? "PUBLIC" : "PRIVATE", status);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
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

    /**
     * 按外键依赖顺序清理测试数据。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }
}
