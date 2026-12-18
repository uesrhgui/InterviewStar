package com.interviewstar.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.admin.security.JwtService;
import com.interviewstar.admin.security.UserPrincipal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Admin 服务集成测试，验证系统总览、操作日志、内部审计接口和 JWT 管理员权限。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminDashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 清理全部测试事实表，避免测试间共享状态。
     */
    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM admin_operation_log");
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证总览从共享 MySQL 当前事实中聚合用户、内容、面试、会员、导入和审计指标。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void dashboardAggregatesCurrentBusinessFacts() throws Exception {
        long adminId = insertUser("overview_admin", "ADMIN", "ENABLED", null);
        long vipId = insertUser("overview_vip", "USER", "ENABLED", LocalDateTime.now().plusDays(20));
        long expiredId = insertUser("overview_expired", "USER", "ENABLED", LocalDateTime.now().minusDays(1));
        insertUser("overview_disabled", "USER", "DISABLED", null);
        insertUser("overview_banned", "BAN", "ENABLED", null);

        insertBank("SYSTEM", "READY", true);
        insertBank("USER", "READY", false);
        insertQuestion("SYSTEM", true);
        insertQuestion("SYSTEM", false);
        insertQuestion("USER", false);
        insertInterview("INIT");
        insertInterview("COMPLETED");
        insertMembershipOrder("PAID", 1990, LocalDateTime.now());
        insertMembershipOrder("PENDING", 1990, null);
        insertImportTask("SUCCESS");
        insertWeakPoint();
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
     * 验证内部审计事件写入后可由管理员分页日志接口立即查询。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void internalAuditEventPersistsAndIsQueryable() throws Exception {
        long adminId = insertUser("audit_admin", "ADMIN", "ENABLED", null);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("adminId", adminId);
        event.put("adminAccount", "audit_admin");
        event.put("action", "CREATE");
        event.put("resourceType", "QUESTION_BANK");
        event.put("resourceId", "42");
        event.put("description", "新增官方题库");
        event.put("requestMethod", "POST");
        event.put("requestPath", "/api/v1/questionBank/add");
        event.put("resultStatus", "SUCCESS");
        event.put("errorMessage", null);
        event.put("durationMs", 18);
        event.put("ipAddress", "127.0.0.1");
        event.put("userAgent", "integration-test");
        event.put("traceId", "trace-audit-1234");
        event.put("createdAt", "2026-12-18T13:00:00Z");

        mockMvc.perform(post("/internal/v1/admin/audit-events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(event)))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM admin_operation_log", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT admin_account FROM admin_operation_log", String.class)).isEqualTo("audit_admin");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT action FROM admin_operation_log", String.class)).isEqualTo("CREATE");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT trace_id FROM admin_operation_log", String.class)).isEqualTo("trace-audit-1234");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT created_at FROM admin_operation_log", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 18, 21, 0));

        mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", bearer(adminId, "audit_admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "current", 1,
                                "pageSize", 20,
                                "action", "CREATE",
                                "resourceType", "QUESTION_BANK",
                                "keyword", "新增官方题库"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].adminAccount").value("audit_admin"))
                .andExpect(jsonPath("$.data.records[0].description").value("新增官方题库"))
                .andExpect(jsonPath("$.data.records[0].traceId").value("trace-audit-1234"));
    }

    /**
     * 验证内部审计接口对缺少必填字段的事件返回可被 Feign 解码的统一错误响应。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void internalAuditEventRejectsInvalidPayloadWithUnifiedError() throws Exception {
        mockMvc.perform(post("/internal/v1/admin/audit-events")
                        .header("X-Trace-Id", "audit-error-1234")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "adminId", 1,
                                "adminAccount", "audit_admin",
                                "action", "CREATE",
                                "resourceType", "QUESTION_BANK",
                                "requestMethod", "POST",
                                "requestPath", "/api/v1/questionBank/add",
                                "resultStatus", "SUCCESS"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("审计事件缺少必填字段"))
                .andExpect(jsonPath("$.traceId").value("audit-error-1234"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM admin_operation_log", Integer.class)).isZero();
    }

    /**
     * 验证匿名用户和普通用户均不能访问管理员总览与操作日志接口。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void anonymousAndNormalUserCannotAccessAdminEndpoints() throws Exception {
        long userId = insertUser("normal_user", "USER", "ENABLED", LocalDateTime.now().plusDays(30));
        String userToken = bearer(userId, "normal_user", "USER");

        mockMvc.perform(get("/api/v1/admin/dashboard/overview"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/v1/admin/dashboard/overview")
                        .header("Authorization", userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("current", 1, "pageSize", 20))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101));
    }

    /**
     * 验证操作日志按时间倒序分页并支持动作、资源类型和关键词筛选。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void operationLogsSupportFiltersAndPagination() throws Exception {
        long adminId = insertUser("page_admin", "ADMIN", "ENABLED", null);
        LocalDateTime base = LocalDateTime.of(2026, 12, 18, 12, 0);
        for (int i = 0; i < 25; i++) {
            insertOperationLog(adminId, "page_admin",
                    i % 2 == 0 ? "CREATE" : "DELETE",
                    i % 2 == 0 ? "QUESTION_BANK" : "QUESTION",
                    "批量操作-" + i,
                    i % 5 == 0 ? "FAILED" : "SUCCESS",
                    null,
                    base.minusMinutes(i));
        }
        String token = bearer(adminId, "page_admin", "ADMIN");

        MvcResult firstPage = mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("current", 1, "pageSize", 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(25))
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.records.length()").value(10))
                .andReturn();
        JsonNode firstRecords = responseJson(firstPage).path("data").path("records");
        assertThat(firstRecords.get(0).path("description").asText()).isEqualTo("批量操作-0");
        assertThat(firstRecords.get(9).path("description").asText()).isEqualTo("批量操作-9");

        mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("current", 3, "pageSize", 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records.length()").value(5));

        mockMvc.perform(post("/api/v1/admin/operation-logs/list")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "current", 1,
                                "pageSize", 20,
                                "action", "CREATE",
                                "resourceType", "QUESTION_BANK",
                                "keyword", "批量操作"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(13));
    }

    /**
     * 验证已注销令牌即使签名合法也会被 Redis 黑名单拒绝。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void revokedAdminTokenIsRejected() throws Exception {
        long adminId = insertUser("revoked_admin", "ADMIN", "ENABLED", null);
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(true);

        mockMvc.perform(get("/api/v1/admin/dashboard/overview")
                        .header("Authorization", bearer(adminId, "revoked_admin", "ADMIN")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    /**
     * 验证禁用管理员账号无法继续访问管理接口。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void disabledAdminTokenIsRejected() throws Exception {
        long adminId = insertUser("disabled_admin", "ADMIN", "DISABLED", null);

        mockMvc.perform(get("/api/v1/admin/dashboard/overview")
                        .header("Authorization", bearer(adminId, "disabled_admin", "ADMIN")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    /**
     * 验证 Admin 服务健康接口不依赖数据库或外部组件。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void healthEndpointIsAvailable() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("interviewstar-admin"));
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
        jdbcTemplate.update("INSERT INTO users(username, role, status, member_expire_at) VALUES (?, ?, ?, ?)",
                account, role, status, memberExpireAt);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = ?", Long.class, account);
    }

    /**
     * 插入测试题库。
     *
     * @param ownerType 归属类型
     * @param status 状态
     * @param memberOnly 是否会员专享
     */
    private void insertBank(String ownerType, String status, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question_bank(owner_type, status, member_only) VALUES (?, ?, ?)",
                ownerType, status, memberOnly);
    }

    /**
     * 插入测试题目。
     *
     * @param ownerType 归属类型
     * @param memberOnly 是否会员专享
     */
    private void insertQuestion(String ownerType, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question(owner_type, member_only) VALUES (?, ?)",
                ownerType, memberOnly);
    }

    /**
     * 插入面试会话。
     *
     * @param status 状态
     */
    private void insertInterview(String status) {
        jdbcTemplate.update("INSERT INTO interview_session(status) VALUES (?)", status);
    }

    /**
     * 插入会员订单。
     *
     * @param status 状态
     * @param amountFen 金额
     * @param paidAt 支付时间
     */
    private void insertMembershipOrder(String status, int amountFen, LocalDateTime paidAt) {
        jdbcTemplate.update("INSERT INTO membership_order(status, amount_fen, paid_at) VALUES (?, ?, ?)",
                status, amountFen, paidAt);
    }

    /**
     * 插入导入任务。
     *
     * @param status 状态
     */
    private void insertImportTask(String status) {
        jdbcTemplate.update("INSERT INTO question_import_task(status) VALUES (?)", status);
    }

    /**
     * 插入用户薄弱点。
     */
    private void insertWeakPoint() {
        jdbcTemplate.update("INSERT INTO user_weak_point(created_at) VALUES (CURRENT_TIMESTAMP(3))");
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
