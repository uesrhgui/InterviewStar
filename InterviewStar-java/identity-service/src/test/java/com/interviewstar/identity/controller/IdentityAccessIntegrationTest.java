package com.interviewstar.identity.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.contracts.admin.AdminAuditClient;
import com.interviewstar.identity.security.JwtService;
import com.interviewstar.identity.security.UserPrincipal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Identity 访问上下文与会员状态接口集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityAccessIntegrationTest {

    private static final String PASSWORD = "secret12";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private AdminAuditClient adminAuditClient;

    /**
     * 重置 Redis 替身并清空用户与额度测试数据。
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate, adminAuditClient);
        jdbcTemplate.update("DELETE FROM interview_quota_reservation");
        jdbcTemplate.update("DELETE FROM membership_renewal_log");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
    }

    /**
     * 验证普通用户、会员和管理员调用会员状态接口时额度与套餐快照正确。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void membershipStatusReflectsRoleMembershipAndQuotaUsage() throws Exception {
        LocalDate usageMonth = LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1);
        long freeUserId = insertUser("free_user", "USER", "ENABLED", null);
        jdbcTemplate.update("INSERT INTO interview_quota_usage(user_id,usage_month,used_count) "
                + "VALUES (?,?,?)", freeUserId, usageMonth, 1);
        mockMvc.perform(get("/api/v1/membership/me")
                        .header("Authorization", bearer(freeUserId, "free_user", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(false))
                .andExpect(jsonPath("$.data.monthlyInterviewUsed").value(1))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(1))
                .andExpect(jsonPath("$.data.monthlyInterviewRemaining").value(0))
                .andExpect(jsonPath("$.data.unlimited").value(false))
                .andExpect(jsonPath("$.data.planCode").value("monthly"))
                .andExpect(jsonPath("$.data.priceFen").value(1990));

        long memberId = insertUser("member_user", "USER", "ENABLED",
                LocalDateTime.now(BUSINESS_ZONE).plusDays(10));
        jdbcTemplate.update("INSERT INTO interview_quota_usage(user_id,usage_month,used_count) "
                + "VALUES (?,?,?)", memberId, usageMonth, 2);
        mockMvc.perform(get("/api/v1/membership/me")
                        .header("Authorization", bearer(memberId, "member_user", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true))
                .andExpect(jsonPath("$.data.memberExpireAt").isNotEmpty())
                .andExpect(jsonPath("$.data.monthlyInterviewUsed").value(2))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(3))
                .andExpect(jsonPath("$.data.monthlyInterviewRemaining").value(1))
                .andExpect(jsonPath("$.data.memberMonthlyInterviews").value(3));

        long adminId = insertUser("admin_user", "ADMIN", "ENABLED", null);
        mockMvc.perform(get("/api/v1/membership/me")
                        .header("Authorization", bearer(adminId, "admin_user", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unlimited").value(true))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(-1))
                .andExpect(jsonPath("$.data.monthlyInterviewRemaining").value(-1));
    }

    /**
     * 验证既有 IdentityAccessClient 契约返回裸 DTO、状态映射和未知用户 404。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void accessContextMatchesExistingIdentityContract() throws Exception {
        LocalDateTime expireAt = LocalDateTime.now(BUSINESS_ZONE).plusDays(5);
        long memberId = insertUser("context_member", "USER", "ENABLED", expireAt);
        mockMvc.perform(get("/internal/v1/identity/users/{userId}/access-context", memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(memberId))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.memberExpireAt").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());

        long disabledId = insertUser("context_disabled", "USER", "DISABLED", null);
        mockMvc.perform(get("/internal/v1/identity/users/{userId}/access-context", disabledId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.member").value(false));

        long bannedId = insertUser("context_banned", "BAN", "ENABLED", expireAt);
        mockMvc.perform(get("/internal/v1/identity/users/{userId}/access-context", bannedId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("BAN"))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.member").value(false));

        mockMvc.perform(get("/internal/v1/identity/users/{userId}/access-context", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证健康检查、CORS 预检、匿名 401 与 X-Trace-Id 透传。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void healthCorsAndTraceIdWork() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("interviewstar-identity"));
        mockMvc.perform(options("/api/v1/user/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("X-Trace-Id", "identity-trace-1234"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Trace-Id", "identity-trace-1234"))
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.traceId").value("identity-trace-1234"));
    }

    /**
     * 生成指定用户的 Bearer 请求头值。
     *
     * @param userId 用户 ID
     * @param account 用户账号
     * @param role 用户角色
     * @return Bearer 请求头值
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }

    /**
     * 插入测试用户并返回 ID。
     *
     * @param account 用户账号
     * @param role 用户角色
     * @param status 用户状态
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, String status, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status,member_expire_at) "
                        + "VALUES (?,?,?,?,?)",
                account, passwordEncoder.encode(PASSWORD), role, status, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }
}
