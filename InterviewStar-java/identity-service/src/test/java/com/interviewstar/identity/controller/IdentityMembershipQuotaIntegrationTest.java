package com.interviewstar.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.contracts.admin.AdminAuditClient;
import com.interviewstar.contracts.identity.InterviewQuotaReservationDTO;
import com.interviewstar.contracts.identity.InterviewQuotaReservationRequest;
import com.interviewstar.contracts.identity.MembershipRenewalRequest;
import com.interviewstar.contracts.identity.MembershipStatusDTO;
import com.interviewstar.identity.common.exception.BusinessException;
import com.interviewstar.identity.service.identity.IdentityMembershipQuotaService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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

/**
 * Identity 内部会员续期与面试额度预占、确认、释放集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityMembershipQuotaIntegrationTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private IdentityMembershipQuotaService membershipQuotaService;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private AdminAuditClient adminAuditClient;

    /**
     * 清空幂等日志、预占记录、额度表和用户表，确保测试隔离。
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
     * 验证会员续期首次顺延、同幂等键重复调用不叠加、不同订单叠加以及参数冲突返回 409。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void renewMembershipIsIdempotentStacksAcrossKeysAndRejectsConflicts() throws Exception {
        long userId = insertUser("renew_user", "USER", "ENABLED", null);
        long otherUserId = insertUser("renew_other", "USER", "ENABLED", null);

        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-1001\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.memberActive").value(true))
                .andExpect(jsonPath("$.monthlyInterviewLimit").value(3))
                .andExpect(jsonPath("$.monthlyInterviewRemaining").value(3))
                .andExpect(jsonPath("$.data").doesNotExist());

        LocalDateTime firstExpire = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(firstExpire).isAfter(LocalDateTime.now(BUSINESS_ZONE).plusDays(29));
        assertThat(firstExpire).isBefore(LocalDateTime.now(BUSINESS_ZONE).plusDays(31));

        // 相同幂等键重试不应再次顺延
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-1001\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberActive").value(true));
        LocalDateTime afterRetry = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(afterRetry).isEqualTo(firstExpire);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM membership_renewal_log", Integer.class)).isEqualTo(1);

        // 不同幂等键在当前有效期上继续顺延
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-1002\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberActive").value(true));
        LocalDateTime afterSecond = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(afterSecond).isAfter(firstExpire.plusDays(29));

        // 相同幂等键但用户或天数不一致时返回 409
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", otherUserId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-1001\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-1001\",\"durationDays\":60,\"source\":\"MOCK\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));
    }

    /**
     * 验证并发使用相同幂等键续期时仅顺延一次。
     *
     * @throws Exception 并发执行失败时抛出
     */
    @Test
    void concurrentRenewMembershipWithSameKeyExtendsOnce() throws Exception {
        long userId = insertUser("concurrent_renew", "USER", "ENABLED", null);
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MembershipStatusDTO>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return membershipQuotaService.renewMembership(
                            userId, new MembershipRenewalRequest("MS-CONCURRENT", 30, "MOCK"));
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<MembershipStatusDTO> future : futures) {
                assertThat(future.get(15, TimeUnit.SECONDS).memberActive()).isTrue();
            }
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
        LocalDateTime expireAt = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(expireAt).isAfter(LocalDateTime.now(BUSINESS_ZONE).plusDays(29));
        assertThat(expireAt).isBefore(LocalDateTime.now(BUSINESS_ZONE).plusDays(31));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM membership_renewal_log", Integer.class)).isEqualTo(1);
    }

    /**
     * 验证续期接口拒绝管理员、不存在用户、禁用账号与非法参数。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void renewMembershipEnforcesUserStateAndRoleRules() throws Exception {
        long adminId = insertUser("renew_admin", "ADMIN", "ENABLED", null);
        long disabledId = insertUser("renew_disabled", "USER", "DISABLED", null);

        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", adminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-ADMIN\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", disabledId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-DISABLED\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", 999999L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\"MS-MISSING\",\"durationDays\":30,\"source\":\"MOCK\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/membership/renewals", adminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":\" \",\"durationDays\":0,\"source\":\"MOCK\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    /**
     * 验证普通用户额度 1 次、同键幂等、确认幂等及已确认不可释放。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void regularUserQuotaReserveConfirmAndConflictRules() throws Exception {
        long userId = insertUser("quota_regular", "USER", "ENABLED", null);

        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-reg-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.usedCount").value(1))
                .andExpect(jsonPath("$.limit").value(1))
                .andExpect(jsonPath("$.remaining").value(0))
                .andExpect(jsonPath("$.unlimited").value(false))
                .andExpect(jsonPath("$.data").doesNotExist());

        // 同 key 幂等重试不重复扣减
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-reg-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.usedCount").value(1));

        // 第二次不同 key 返回 42901
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-reg-2\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));

        // 确认与重复确认均幂等
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/confirm", "res-reg-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/confirm", "res-reg-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // 已确认记录不可释放
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/release", "res-reg-1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));
    }

    /**
     * 验证会员额度 3 次上限、预占释放返还额度、已释放不可确认以及未知预占键返回 404。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void memberQuotaReleaseRestoresUsageAndBlocksReconfirm() throws Exception {
        long memberId = insertUser("quota_member", "USER", "ENABLED",
                LocalDateTime.now(BUSINESS_ZONE).plusDays(20));

        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", memberId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reservationKey\":\"res-mem-" + i + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.usedCount").value(i))
                    .andExpect(jsonPath("$.limit").value(3));
        }
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", memberId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-mem-4\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));

        // 释放第 3 次并重复释放验证幂等
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/release", "res-mem-3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.usedCount").value(2))
                .andExpect(jsonPath("$.remaining").value(1));
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/release", "res-mem-3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.usedCount").value(2));

        // 已释放记录不可确认也不可再次预占
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/confirm", "res-mem-3"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", memberId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-mem-3\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40900));

        // 释放后可重新使用该额度
        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", memberId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-mem-5\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedCount").value(3));

        // 未知键返回 404
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/confirm", "missing-key"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/release", "missing-key"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证管理员预占写入 BYPASSED 且不写入月度额度表，确认与释放均幂等。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void adminQuotaIsBypassedWithoutUsageRecord() throws Exception {
        long adminId = insertUser("quota_admin", "ADMIN", "ENABLED", null);

        mockMvc.perform(post("/internal/v1/identity/users/{userId}/interview-quota/reservations", adminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationKey\":\"res-admin-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BYPASSED"))
                .andExpect(jsonPath("$.unlimited").value(true))
                .andExpect(jsonPath("$.limit").value(-1))
                .andExpect(jsonPath("$.remaining").value(-1));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_quota_usage WHERE user_id = ?", Integer.class, adminId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT counted FROM interview_quota_reservation WHERE reservation_key = 'res-admin-1'",
                Integer.class)).isZero();

        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/confirm", "res-admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BYPASSED"));
        mockMvc.perform(post("/internal/v1/identity/interview-quota/reservations/{key}/release", "res-admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BYPASSED"));
    }

    /**
     * 验证 8 线程并发预占普通用户额度时仅 1 个请求成功，其余返回 42901。
     *
     * @throws Exception 并发执行失败时抛出
     */
    @Test
    void concurrentQuotaReservationCannotExceedLimit() throws Exception {
        long userId = insertUser("quota_concurrent", "USER", "ENABLED", null);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<InterviewQuotaReservationDTO>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                String key = "res-concurrent-" + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return membershipQuotaService.reserveInterviewQuota(
                            userId, new InterviewQuotaReservationRequest(key));
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int success = 0;
            int rejected = 0;
            for (Future<InterviewQuotaReservationDTO> future : futures) {
                try {
                    future.get(15, TimeUnit.SECONDS);
                    success++;
                } catch (ExecutionException exception) {
                    assertThat(exception.getCause()).isInstanceOf(BusinessException.class);
                    assertThat(((BusinessException) exception.getCause()).getCode()).isEqualTo(42901);
                    rejected++;
                }
            }
            assertThat(success).isEqualTo(1);
            assertThat(rejected).isEqualTo(threads - 1);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT used_count FROM interview_quota_usage WHERE user_id = ?", Integer.class, userId))
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    /**
     * 插入测试用户并返回 ID。
     *
     * @param account 用户账号
     * @param role 角色
     * @param status 状态
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, String status, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status,member_expire_at) "
                        + "VALUES (?,'hash',?,?,?)",
                account, role, status, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }
}
