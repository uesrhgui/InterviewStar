package com.interviewstar.platform.controller.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.security.JwtService;
import com.interviewstar.platform.security.UserPrincipal;
import io.milvus.v2.client.MilvusClientV2;
import java.time.LocalDateTime;
import java.util.Map;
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
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 管理员总览与操作日志集成测试，验证指标聚合、审计切面和管理员访问边界。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminDashboardControllerTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册 Testcontainers MySQL、Redis 和 JWT 测试配置。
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
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ChatModel chatModel;

    @MockitoBean
    private MilvusClientV2 milvusClient;

    /**
     * 按外键顺序清理总览与审计测试数据。
     */
    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM admin_operation_log");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证总览返回用户、会员、题库、题目、面试、支付、导入和审计的真实聚合值。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void dashboardAggregatesCurrentBusinessFacts() throws Exception {
        long adminId = insertUser("overview_admin", "ADMIN", "ENABLED", null);
        long vipId = insertUser("overview_vip", "USER", "ENABLED", LocalDateTime.now().plusDays(20));
        long expiredId = insertUser("overview_expired", "USER", "ENABLED", LocalDateTime.now().minusDays(1));
        insertUser("overview_disabled", "USER", "DISABLED", null);
        insertUser("overview_banned", "BAN", "ENABLED", null);

        long officialBankId = insertBank("Official member bank", "SYSTEM", null, "PUBLIC", "READY", true);
        insertBank("Personal bank", "USER", expiredId, "PRIVATE", "READY", false);
        insertQuestion("Official member question", "SYSTEM", null, true);
        insertQuestion("Official free question", "SYSTEM", null, false);
        insertQuestion("Personal question", "USER", expiredId, false);
        insertInterview(vipId, "INIT");
        insertInterview(expiredId, "COMPLETED");
        insertMembershipOrder(vipId, "PAID", 1990, LocalDateTime.now());
        insertMembershipOrder(expiredId, "PENDING", 1990, null);
        insertImportTask(officialBankId, adminId, "overview-import", "SUCCESS");
        insertWeakPoint(vipId, "数据库事务");
        insertOperationLog(adminId, "overview_admin", "CREATE", "QUESTION_BANK",
                "批量初始化测试题库", "SUCCESS", null, LocalDateTime.now().minusMinutes(5));
        insertOperationLog(adminId, "overview_admin", "DELETE", "QUESTION",
                "删除测试题目", "FAILED", "测试失败摘要", LocalDateTime.now().minusMinutes(2));

        mockMvc.perform(get("/api/v1/admin/dashboard/overview")
                        .header("Authorization", bearer(adminId, "overview_admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.users.total").value(5))
                .andExpect(jsonPath("$.data.users.active").value(4))
                .andExpect(jsonPath("$.data.users.disabled").value(1))
                .andExpect(jsonPath("$.data.users.admins").value(1))
                .andExpect(jsonPath("$.data.users.vip").value(1))
                .andExpect(jsonPath("$.data.users.expiredVip").value(1))
                .andExpect(jsonPath("$.data.users.banned").value(1))
                .andExpect(jsonPath("$.data.content.totalBanks").value(2))
                .andExpect(jsonPath("$.data.content.officialBanks").value(1))
                .andExpect(jsonPath("$.data.content.personalBanks").value(1))
                .andExpect(jsonPath("$.data.content.memberBanks").value(1))
                .andExpect(jsonPath("$.data.content.totalQuestions").value(3))
                .andExpect(jsonPath("$.data.content.officialQuestions").value(2))
                .andExpect(jsonPath("$.data.content.memberQuestions").value(1))
                .andExpect(jsonPath("$.data.interviews.total").value(2))
                .andExpect(jsonPath("$.data.interviews.active").value(1))
                .andExpect(jsonPath("$.data.interviews.completed").value(1))
                .andExpect(jsonPath("$.data.interviews.weakPoints").value(1))
                .andExpect(jsonPath("$.data.membership.paidOrders").value(1))
                .andExpect(jsonPath("$.data.membership.paidRevenueFen").value(1990))
                .andExpect(jsonPath("$.data.membership.pendingOrders").value(1))
                .andExpect(jsonPath("$.data.imports.total").value(1))
                .andExpect(jsonPath("$.data.imports.success").value(1))
                .andExpect(jsonPath("$.data.audit.total").value(2))
                .andExpect(jsonPath("$.data.audit.failedToday").value(1))
                .andExpect(jsonPath("$.data.recentOperations.length()").value(2))
                .andExpect(jsonPath("$.data.platform.registrationGiftDays").value(30));
    }

    /**
     * 验证管理员成功与失败写操作均记录，普通用户写操作不进入管理员日志。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void adminWritesAreAuditedAndNormalUserWritesAreIgnored() throws Exception {
        long adminId = insertUser("audit_admin", "ADMIN", "ENABLED", null);
        long userId = insertUser("audit_user", "USER", "ENABLED", LocalDateTime.now().plusDays(30));
        String adminToken = bearer(adminId, "audit_admin", "ADMIN");
        String userToken = bearer(userId, "audit_user", "USER");

        MvcResult createResult = mockMvc.perform(post("/api/v1/questionBank/add")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Audit official bank", "status", "READY"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();
        long bankId = responseJson(createResult).path("data").asLong();

        mockMvc.perform(post("/api/v1/question-banks")
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "User private bank"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "audit_admin", "userRole", "USER"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户账号重复"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM admin_operation_log", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT resource_id FROM admin_operation_log WHERE result_status = 'SUCCESS'", String.class))
                .isEqualTo(String.valueOf(bankId));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT description FROM admin_operation_log WHERE result_status = 'SUCCESS'", String.class))
                .isEqualTo("新增官方题库");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT error_message FROM admin_operation_log WHERE result_status = 'FAILED'", String.class))
                .isEqualTo("用户账号重复");

        MvcResult listResult = mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("current", 1, "pageSize", 20))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andReturn();
        JsonNode records = responseJson(listResult).path("data").path("records");
        assertThat(records).hasSize(2);
        assertThat(records.get(0).path("adminAccount").asText()).isEqualTo("audit_admin");

        mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("current", 1, "pageSize", 20,
                                "action", "CREATE", "resourceType", "QUESTION_BANK"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].description").value("新增官方题库"));
    }

    /**
     * 验证普通用户不能访问系统总览和管理员操作日志。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void normalUserCannotAccessAdminOverviewOrOperationLogs() throws Exception {
        long userId = insertUser("overview_regular", "USER", "ENABLED", LocalDateTime.now().plusDays(30));
        String authorization = bearer(userId, "overview_regular", "USER");
        mockMvc.perform(get("/api/v1/admin/dashboard/overview")
                        .header("Authorization", authorization))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("current", 1, "pageSize", 20))))
                .andExpect(status().isForbidden());
    }

    /**
     * 插入测试用户。
     *
     * @param account 账号
     * @param role 角色
     * @param status 状态
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, String status, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("""
                        INSERT INTO users(username, password_hash, role, status, member_expire_at)
                        VALUES (?, 'hash', ?, ?, ?)
                        """,
                account, role, status, memberExpireAt);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = ?", Long.class, account);
    }

    /**
     * 插入题库并返回 ID。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param visibility 可见范围
     * @param status 状态
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId, String visibility,
            String status, boolean memberOnly) {
        jdbcTemplate.update("""
                        INSERT INTO question_bank
                            (title, owner_type, owner_id, visibility, status, member_only)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                title, ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM question_bank WHERE title = ?", Long.class, title);
    }

    /**
     * 插入题目。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param memberOnly 是否会员专享
     */
    private void insertQuestion(String title, String ownerType, Long ownerId, boolean memberOnly) {
        jdbcTemplate.update("""
                        INSERT INTO question
                            (title, content, question_type, difficulty, member_only, owner_type,
                             owner_id, content_hash, source_type)
                        VALUES (?, 'question content', 'BASIC', 'MEDIUM', ?, ?, ?, ?, 'ADMIN')
                        """,
                title, memberOnly, ownerType, ownerId, "a".repeat(64));
    }

    /**
     * 插入面试会话。
     *
     * @param userId 用户 ID
     * @param status 状态
     */
    private void insertInterview(long userId, String status) {
        jdbcTemplate.update("""
                        INSERT INTO interview_session
                            (user_id, jd_text, resume_text, status, selected_bank_ids_json)
                        VALUES (?, 'JD', 'Resume', ?, JSON_ARRAY())
                        """,
                userId, status);
    }

    /**
     * 插入会员订单。
     *
     * @param userId 用户 ID
     * @param status 状态
     * @param amountFen 金额
     * @param paidAt 支付时间
     */
    private void insertMembershipOrder(long userId, String status, int amountFen, LocalDateTime paidAt) {
        jdbcTemplate.update("""
                        INSERT INTO membership_order
                            (order_no, user_id, plan_code, plan_name, amount_fen,
                             duration_days, channel, status, paid_at)
                        VALUES (?, ?, 'monthly', '面试会员', ?, 30, 'MOCK', ?, ?)
                        """,
                "ORDER-" + userId + "-" + status, userId, amountFen, status, paidAt);
    }

    /**
     * 插入导入任务。
     *
     * @param bankId 题库 ID
     * @param userId 用户 ID
     * @param idempotencyKey 幂等键
     * @param status 状态
     */
    private void insertImportTask(long bankId, long userId, String idempotencyKey, String status) {
        jdbcTemplate.update("""
                        INSERT INTO question_import_task
                            (question_bank_id, user_id, original_filename, stored_file_key,
                             file_hash, idempotency_key, status, total_count, success_count)
                        VALUES (?, ?, 'questions.txt', 'stored/questions.txt', ?, ?, ?, 1, 1)
                        """,
                bankId, userId, "b".repeat(64), idempotencyKey, status);
    }

    /**
     * 插入用户薄弱点。
     *
     * @param userId 用户 ID
     * @param topic 主题
     */
    private void insertWeakPoint(long userId, String topic) {
        jdbcTemplate.update("""
                        INSERT INTO user_weak_point
                            (user_id, topic, latest_score, hit_count, wrong_count, last_seen)
                        VALUES (?, ?, 60, 1, 1, CURRENT_TIMESTAMP(3))
                        """,
                userId, topic);
    }

    /**
     * 插入历史操作日志记录。
     *
     * @param adminId 管理员 ID
     * @param adminAccount 管理员账号
     * @param action 操作类型
     * @param resourceType 资源类型
     * @param description 描述
     * @param resultStatus 结果状态
     * @param errorMessage 错误摘要
     * @param createdAt 创建时间
     */
    private void insertOperationLog(long adminId, String adminAccount, String action, String resourceType,
            String description, String resultStatus, String errorMessage, LocalDateTime createdAt) {
        jdbcTemplate.update("""
                        INSERT INTO admin_operation_log
                            (admin_id, admin_account, action, resource_type, description,
                             request_method, request_path, result_status, error_message,
                             duration_ms, ip_address, trace_id, created_at)
                        VALUES (?, ?, ?, ?, ?, 'POST', '/api/v1/admin/test', ?, ?, 5,
                                '127.0.0.1', 'seed-trace', ?)
                        """,
                adminId, adminAccount, action, resourceType, description,
                resultStatus, errorMessage, createdAt);
    }

    /**
     * 构造 Bearer 请求头。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param role 角色
     * @return Authorization 请求头值
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }

    /**
     * 将对象序列化为 JSON。
     *
     * @param value 待序列化对象
     * @return JSON 文本
     * @throws Exception 序列化失败时抛出
     */
    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    /**
     * 解析 MockMvc 响应 JSON。
     *
     * @param result MockMvc 执行结果
     * @return JSON 根节点
     * @throws Exception 解析失败时抛出
     */
    private JsonNode responseJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
