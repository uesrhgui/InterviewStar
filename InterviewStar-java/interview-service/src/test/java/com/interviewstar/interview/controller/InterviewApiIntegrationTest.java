package com.interviewstar.interview.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.contracts.common.RemoteServiceException;
import com.interviewstar.contracts.identity.IdentityAccessClient;
import com.interviewstar.contracts.identity.InterviewQuotaReservationDTO;
import com.interviewstar.contracts.identity.InterviewQuotaReservationRequest;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.interview.model.InterviewCreateRequest;
import com.interviewstar.interview.model.InterviewSession;
import com.interviewstar.interview.security.JwtService;
import com.interviewstar.interview.security.UserPrincipal;
import com.interviewstar.interview.service.InterviewService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Interview 服务 REST 集成测试，验证会话所有权、Identity 额度预占/确认/释放、题库范围、删除和内部摘要契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InterviewApiIntegrationTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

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

    @MockitoSpyBean
    private InterviewSessionMapper sessionMapper;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private IdentityAccessClient identityAccessClient;

    private final Map<Long, Integer> fakeUsedByUser = new ConcurrentHashMap<>();
    private final Map<String, FakeReservation> fakeReservations = new ConcurrentHashMap<>();

    /**
     * 清理全部共享事实表并重置 Identity 额度契约替身，保持每个测试独立。
     */
    @BeforeEach
    void cleanDatabase() {
        reset(stringRedisTemplate, identityAccessClient, sessionMapper);
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
        fakeUsedByUser.clear();
        fakeReservations.clear();
        stubQuotaContract();
    }

    /**
     * 验证创建面试后事实入库、响应不泄露原始 JD/简历、透传追踪号，并依次预占与确认额度。
     *
     * @throws Exception 请求或解析失败时抛出
     */
    @Test
    void createAndGetOwnedInterviewPersistsFactsWithoutSensitiveResponse() throws Exception {
        long userId = insertUser("interview_owner", "USER", null);
        long bankId = insertBank("Java 基础", "SYSTEM", null, "PUBLIC", "READY", false);

        MvcResult result = create(userId, "interview_owner", "USER", "JD 文本", "简历文本", bankId)
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "trace-interview-1234"))
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();
        long interviewId = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").asLong();

        verify(identityAccessClient).reserveInterviewQuota(
                Mockito.eq(userId), any(InterviewQuotaReservationRequest.class));
        verify(identityAccessClient).confirmInterviewQuota(anyString());
        verify(identityAccessClient, never()).releaseInterviewQuota(anyString());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM interview_session WHERE id = ?", String.class, interviewId)).isEqualTo("INIT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT jd_text FROM interview_session WHERE id = ?", String.class, interviewId)).isEqualTo("JD 文本");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT resume_text FROM interview_session WHERE id = ?", String.class, interviewId)).isEqualTo("简历文本");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retention_expires_at FROM interview_session WHERE id = ?",
                LocalDateTime.class, interviewId)).isNotNull();

        mockMvc.perform(get("/api/v1/interviews/{id}", interviewId)
                        .header("Authorization", bearer(userId, "interview_owner", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INIT"))
                .andExpect(jsonPath("$.data.selectedBankIds[0]").value(bankId))
                .andExpect(jsonPath("$.data.jd").doesNotExist())
                .andExpect(jsonPath("$.data.resume").doesNotExist());
        mockMvc.perform(get("/api/v1/interviews/{id}/questions", interviewId)
                        .header("Authorization", bearer(userId, "interview_owner", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    /**
     * 验证会话持久化失败时会自动调用 releaseInterviewQuota 释放额度且不残留会话。
     */
    @Test
    void persistenceFailureReleasesReservedQuota() {
        long userId = insertUser("release_on_fail", "USER", null);
        Mockito.doThrow(new RuntimeException("模拟数据库写入失败"))
                .when(sessionMapper).insert(any(InterviewSession.class));

        InterviewCreateRequest request = new InterviewCreateRequest();
        request.setJd("JD");
        request.setResume("Resume");

        assertThatThrownBy(() -> interviewService.create(userId, request))
                .isInstanceOf(RuntimeException.class);
        verify(identityAccessClient).reserveInterviewQuota(
                Mockito.eq(userId), any(InterviewQuotaReservationRequest.class));
        verify(identityAccessClient).releaseInterviewQuota(anyString());
        verify(identityAccessClient, never()).confirmInterviewQuota(anyString());
        assertThat(fakeUsedByUser.getOrDefault(userId, 0)).isZero();
    }

    /**
     * 验证其他用户访问会话、题目、票据、报告和导出时统一返回 404。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void otherUserCannotAccessInterviewResources() throws Exception {
        long ownerId = insertUser("session_owner", "USER", null);
        long strangerId = insertUser("session_stranger", "USER", null);
        long interviewId = createInterview(ownerId, "session_owner", "USER");

        for (String path : new String[] {
                "/api/v1/interviews/" + interviewId,
                "/api/v1/interviews/" + interviewId + "/questions",
                "/api/v1/interviews/" + interviewId + "/report",
                "/api/v1/interviews/" + interviewId + "/export"}) {
            mockMvc.perform(get(path).header("Authorization", bearer(strangerId, "session_stranger", "USER")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(40400));
        }
        mockMvc.perform(post("/api/v1/interviews/{id}/ws-ticket", interviewId)
                        .header("Authorization", bearer(strangerId, "session_stranger", "USER")))
                .andExpect(status().isNotFound());
    }

    /**
     * 验证普通用户每月只能创建一场 AI 面试，重复创建返回 42901 且不新增会话。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void regularUserMonthlyInterviewQuotaIsOne() throws Exception {
        long userId = insertUser("quota_user", "USER", null);
        create(userId, "quota_user", "USER", "JD1", "Resume1", null).andExpect(status().isOk());
        create(userId, "quota_user", "USER", "JD2", "Resume2", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE user_id = ?", Integer.class, userId)).isEqualTo(1);
        assertThat(fakeUsedByUser.get(userId)).isEqualTo(1);
    }

    /**
     * 验证有效会员每月可以创建三场 AI 面试，第四场返回 42901。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void memberMonthlyInterviewQuotaIsThree() throws Exception {
        long userId = insertUser("member_quota", "USER", LocalDateTime.now().plusDays(20));
        for (int index = 0; index < 3; index++) {
            create(userId, "member_quota", "USER", "JD" + index, "Resume" + index, null)
                    .andExpect(status().isOk());
        }
        create(userId, "member_quota", "USER", "JD4", "Resume4", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));
    }

    /**
     * 验证管理员不受月度面试额度限制且不计入已消费次数。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void administratorHasUnlimitedMonthlyInterviews() throws Exception {
        long adminId = insertUser("quota_admin", "ADMIN", null);
        for (int index = 0; index < 5; index++) {
            create(adminId, "quota_admin", "ADMIN", "ADMIN-JD" + index, "ADMIN-Resume" + index, null)
                    .andExpect(status().isOk());
        }
        assertThat(fakeUsedByUser.getOrDefault(adminId, 0)).isZero();
        verify(identityAccessClient, atLeastOnce()).confirmInterviewQuota(anyString());
    }

    /**
     * 验证并发创建无法突破普通用户的月度额度，仅允许一个请求成功。
     *
     * @throws Exception 并发执行失败时抛出
     */
    @Test
    void concurrentMonthlyQuotaCannotExceedLimit() throws Exception {
        long userId = insertUser("concurrent_quota", "USER", null);
        int attempts = 8;
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch ready = new CountDownLatch(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < attempts; index++) {
                int sequence = index;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    InterviewCreateRequest request = new InterviewCreateRequest();
                    request.setJd("并发 JD" + sequence);
                    request.setResume("并发简历" + sequence);
                    return interviewService.create(userId, request);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int success = 0;
            int rejected = 0;
            for (Future<Long> future : futures) {
                try {
                    future.get(15, TimeUnit.SECONDS);
                    success++;
                } catch (ExecutionException exception) {
                    assertThat(exception.getCause()).isInstanceOf(BusinessException.class);
                    BusinessException businessException = (BusinessException) exception.getCause();
                    assertThat(businessException.getCode()).isEqualTo(42901);
                    rejected++;
                }
            }
            assertThat(success).isEqualTo(1);
            assertThat(rejected).isEqualTo(attempts - 1);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM interview_session WHERE user_id = ?", Integer.class, userId)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    /**
     * 验证删除面试清除题目快照、逻辑删除报告、不调用 release 且不返还当月额度。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void deletingInterviewClearsSnapshotsAndDoesNotRestoreQuota() throws Exception {
        long userId = insertUser("delete_quota", "USER", null);
        long interviewId = createInterview(userId, "delete_quota", "USER");
        insertQuestion(interviewId, "题目快照");
        insertReport(interviewId);

        mockMvc.perform(delete("/api/v1/interviews/{id}", interviewId)
                        .header("Authorization", bearer(userId, "delete_quota", "USER")))
                .andExpect(status().isOk());

        verify(identityAccessClient, never()).releaseInterviewQuota(anyString());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM interview_session WHERE id = ?", Integer.class, interviewId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM interview_report WHERE interview_id = ?", Integer.class, interviewId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_question WHERE interview_id = ?", Integer.class, interviewId)).isZero();
        create(userId, "delete_quota", "USER", "JD2", "Resume2", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));
    }

    /**
     * 验证他人私有题库和非会员专享题库不能被普通用户选择发起面试。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void inaccessibleBanksCannotBeSelected() throws Exception {
        long bankOwnerId = insertUser("bank_owner", "USER", null);
        long userId = insertUser("bank_stranger", "USER", null);
        long privateBank = insertBank("私有题库", "USER", bankOwnerId, "PRIVATE", "READY", false);
        long memberBank = insertBank("会员题库", "SYSTEM", null, "PUBLIC", "READY", true);

        create(userId, "bank_stranger", "USER", "JD", "Resume", privateBank)
                .andExpect(status().isNotFound());
        create(userId, "bank_stranger", "USER", "JD", "Resume", memberBank)
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_session", Integer.class)).isZero();

        long memberId = insertUser("member_bank_user", "USER", LocalDateTime.now().plusDays(10));
        create(memberId, "member_bank_user", "USER", "JD", "Resume", memberBank)
                .andExpect(status().isOk());
    }

    /**
     * 验证空白 JD 返回 400 且不会写入会话或预占额度。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void blankInputsAreRejected() throws Exception {
        long userId = insertUser("blank_interview", "USER", null);
        create(userId, "blank_interview", "USER", " ", "Resume", null)
                .andExpect(status().isBadRequest());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM interview_session", Integer.class)).isZero();
        verify(identityAccessClient, never()).reserveInterviewQuota(anyLong(), any());
    }

    /**
     * 验证既有 InterviewSummaryClient 内部契约返回裸 DTO，并透传追踪号。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void internalSummaryMatchesExistingFeignContract() throws Exception {
        long userId = insertUser("summary_user", "USER", null);
        long interviewId = createInterview(userId, "summary_user", "USER");

        mockMvc.perform(get("/internal/v1/interviews/{id}/summary", interviewId)
                        .header("X-Trace-Id", "summary-trace-1234"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "summary-trace-1234"))
                .andExpect(jsonPath("$.interviewId").value(interviewId))
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.status").value("INIT"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(get("/internal/v1/interviews/{id}/summary", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证匿名请求被拒绝、Redis 注销黑名单生效且健康接口公开可用。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void securityHealthAndRevokedTokenBehavior() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("interviewstar-interview"));
        mockMvc.perform(get("/api/v1/interviews"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        long userId = insertUser("revoked_user", "USER", null);
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(true);
        mockMvc.perform(get("/api/v1/interviews")
                        .header("Authorization", bearer(userId, "revoked_user", "USER")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    /**
     * 配置线程安全的 Identity 额度预占/确认/释放 stub。
     */
    private void stubQuotaContract() {
        when(identityAccessClient.reserveInterviewQuota(anyLong(), any(InterviewQuotaReservationRequest.class)))
                .thenAnswer(invocation -> {
                    Long userId = invocation.getArgument(0);
                    InterviewQuotaReservationRequest request = invocation.getArgument(1);
                    String key = request.reservationKey();
                    synchronized (fakeReservations) {
                        FakeReservation existing = fakeReservations.get(key);
                        if (existing != null) {
                            return toDto(key, existing, limitOf(userId));
                        }
                        String role = jdbcTemplate.queryForObject(
                                "SELECT role FROM users WHERE id = ?", String.class, userId);
                        if ("ADMIN".equals(role)) {
                            FakeReservation bypassed = new FakeReservation(userId, "BYPASSED", false);
                            fakeReservations.put(key, bypassed);
                            return toDto(key, bypassed, -1);
                        }
                        int limit = limitOf(userId);
                        int used = fakeUsedByUser.getOrDefault(userId, 0);
                        if (used >= limit) {
                            throw new RemoteServiceException(429, 42901, "本月 AI 面试次数已用完", "trace-429");
                        }
                        fakeUsedByUser.put(userId, used + 1);
                        FakeReservation reserved = new FakeReservation(userId, "RESERVED", true);
                        fakeReservations.put(key, reserved);
                        return toDto(key, reserved, limit);
                    }
                });
        when(identityAccessClient.confirmInterviewQuota(anyString()))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(0);
                    synchronized (fakeReservations) {
                        FakeReservation existing = fakeReservations.get(key);
                        if (existing == null) {
                            throw new RemoteServiceException(404, 40400, "额度预占记录不存在", "trace-404");
                        }
                        if (!"BYPASSED".equals(existing.status)) {
                            existing.status = "CONFIRMED";
                        }
                        return toDto(key, existing, "BYPASSED".equals(existing.status) ? -1 : limitOf(existing.userId));
                    }
                });
        when(identityAccessClient.releaseInterviewQuota(anyString()))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(0);
                    synchronized (fakeReservations) {
                        FakeReservation existing = fakeReservations.get(key);
                        if (existing == null) {
                            throw new RemoteServiceException(404, 40400, "额度预占记录不存在", "trace-404");
                        }
                        if ("RESERVED".equals(existing.status) && existing.counted) {
                            fakeUsedByUser.computeIfPresent(existing.userId, (id, count) -> Math.max(count - 1, 0));
                            existing.status = "RELEASED";
                        }
                        return toDto(key, existing, "BYPASSED".equals(existing.status) ? -1 : limitOf(existing.userId));
                    }
                });
    }

    /**
     * 按当前 H2 用户记录计算月度面试上限。
     *
     * @param userId 用户 ID
     * @return 上限，管理员为 -1
     */
    private int limitOf(long userId) {
        String role = jdbcTemplate.queryForObject("SELECT role FROM users WHERE id = ?", String.class, userId);
        if ("ADMIN".equals(role)) {
            return -1;
        }
        LocalDateTime expireAt = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        return expireAt != null && expireAt.isAfter(LocalDateTime.now(BUSINESS_ZONE)) ? 3 : 1;
    }

    /**
     * 将测试预占记录转换为契约 DTO。
     *
     * @param key 预占键
     * @param reservation 预占记录
     * @param limit 上限
     * @return 预占 DTO
     */
    private InterviewQuotaReservationDTO toDto(String key, FakeReservation reservation, int limit) {
        boolean unlimited = limit < 0;
        int used = fakeUsedByUser.getOrDefault(reservation.userId, 0);
        return new InterviewQuotaReservationDTO(
                key,
                reservation.userId,
                reservation.status,
                LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1),
                used,
                limit,
                unlimited ? -1 : Math.max(limit - used, 0),
                unlimited);
    }

    /**
     * 测试用预占内存记录。
     */
    private static final class FakeReservation {
        private final long userId;
        private String status;
        private final boolean counted;

        /**
         * 初始化测试预占记录。
         *
         * @param userId 用户 ID
         * @param status 预占状态
         * @param counted 是否计数
         */
        private FakeReservation(long userId, String status, boolean counted) {
            this.userId = userId;
            this.status = status;
            this.counted = counted;
        }
    }

    /**
     * 创建面试并返回请求动作。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param role 角色
     * @param jd JD 文本
     * @param resume 简历文本
     * @param bankId 可选题库
     * @return 请求动作
     * @throws Exception JSON 序列化失败时抛出
     */
    private org.springframework.test.web.servlet.ResultActions create(
            long userId, String account, String role, String jd, String resume, Long bankId) throws Exception {
        var request = objectMapper.createObjectNode();
        request.put("jd", jd);
        request.put("resume", resume);
        if (bankId != null) {
            request.putArray("selectedBankIds").add(bankId);
        }
        return mockMvc.perform(post("/api/v1/interviews")
                .header("Authorization", bearer(userId, account, role))
                .header("X-Trace-Id", "trace-interview-1234")
                .contentType(MediaType.APPLICATION_JSON)
                .content(request.toString()));
    }

    /**
     * 创建一场面试并返回 ID。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param role 角色
     * @return 面试 ID
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    private long createInterview(long userId, String account, String role) throws Exception {
        String response = create(userId, account, role, "JD", "Resume", null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").asLong();
    }

    /**
     * 插入用户并返回 ID。
     *
     * @param account 账号
     * @param role 角色
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status,member_expire_at) "
                + "VALUES (?, 'hash', ?, 'ENABLED', ?)", account, role, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入题库并返回 ID。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者
     * @param visibility 可见性
     * @param status 状态
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId,
                            String visibility, String status, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question_bank(title,owner_type,owner_id,visibility,status,member_only) "
                + "VALUES (?, ?, ?, ?, ?, ?)", title, ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入题目快照供删除测试使用。
     *
     * @param interviewId 面试 ID
     * @param content 题目快照
     */
    private void insertQuestion(long interviewId, String content) {
        jdbcTemplate.update("INSERT INTO interview_question(interview_id,question_no,source_type,"
                + "question_snapshot,type,difficulty,score_status) VALUES (?, 1, 'LLM', ?, 'BASIC', 'MEDIUM', 'PENDING')",
                interviewId, content);
    }

    /**
     * 插入面试报告供删除测试使用。
     *
     * @param interviewId 面试 ID
     */
    private void insertReport(long interviewId) {
        jdbcTemplate.update("INSERT INTO interview_report(interview_id,overall_score,overall_level,report_json) "
                + "VALUES (?, 75, 'B', '{}')", interviewId);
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
