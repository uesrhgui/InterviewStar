package com.interviewstar.billing.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.billing.mapper.users.UserMapper;
import com.interviewstar.billing.model.entity.users.User;
import com.interviewstar.billing.model.vo.membership.MembershipStatusVO;
import com.interviewstar.billing.security.JwtService;
import com.interviewstar.billing.security.UserPrincipal;
import com.interviewstar.billing.service.membership.MembershipService;
import com.interviewstar.contracts.common.RemoteServiceException;
import com.interviewstar.contracts.identity.IdentityAccessClient;
import com.interviewstar.contracts.identity.MembershipRenewalRequest;
import com.interviewstar.contracts.identity.MembershipStatusDTO;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Billing 服务集成测试，验证订单创建、模拟支付、Identity 续期调用、并发幂等、鉴权和内部订单契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MembershipControllerIntegrationTest {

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
    private MembershipService membershipService;
    @Autowired
    private UserMapper userMapper;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private IdentityAccessClient identityAccessClient;

    private final Map<Long, LocalDateTime> fakeUserExpireMap = new ConcurrentHashMap<>();
    private final Map<String, MembershipStatusDTO> fakeRenewalLog = new ConcurrentHashMap<>();
    private final Map<Long, Integer> fakeUsedCountMap = new ConcurrentHashMap<>();
    private final AtomicInteger renewalWriteCount = new AtomicInteger();

    /**
     * 重置 Redis 黑名单与 Identity 契约替身，并清理全部测试数据。
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate, identityAccessClient);
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM users");
        fakeUserExpireMap.clear();
        fakeRenewalLog.clear();
        fakeUsedCountMap.clear();
        renewalWriteCount.set(0);
        stubIdempotentRenewal();
    }

    /**
     * 验证普通用户可创建服务端定价订单，模拟支付经 Identity 幂等续期且 Billing 不直写 users 表。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void ordinaryUserCanPurchaseAndMockPaymentIsIdempotent() throws Exception {
        long userId = insertUser("membership_buyer", "USER", null);
        String authorization = bearer(userId, "membership_buyer", "USER");

        MvcResult createResult = mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", authorization)
                        .header("X-Trace-Id", "billing-trace-1234")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "billing-trace-1234"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderNo").isNotEmpty())
                .andExpect(jsonPath("$.data.planCode").value("monthly"))
                .andExpect(jsonPath("$.data.planName").value("面试会员"))
                .andExpect(jsonPath("$.data.amountFen").value(1990))
                .andExpect(jsonPath("$.data.durationDays").value(30))
                .andExpect(jsonPath("$.data.channel").value("MOCK"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andReturn();
        String orderNo = responseJson(createResult).path("data").path("orderNo").asText();

        fakeUsedCountMap.put(userId, 1);
        LocalDateTime beforePay = LocalDateTime.now(BUSINESS_ZONE);

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.memberActive").value(true))
                .andExpect(jsonPath("$.data.monthlyInterviewUsed").value(1))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(3))
                .andExpect(jsonPath("$.data.monthlyInterviewRemaining").value(2))
                .andExpect(jsonPath("$.data.memberMonthlyInterviews").value(3))
                .andExpect(jsonPath("$.data.unlimited").value(false))
                .andExpect(jsonPath("$.data.planCode").value("monthly"))
                .andExpect(jsonPath("$.data.planName").value("面试会员"))
                .andExpect(jsonPath("$.data.priceFen").value(1990))
                .andExpect(jsonPath("$.data.durationDays").value(30))
                .andExpect(jsonPath("$.data.mockPaymentEnabled").value(true));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT channel FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("MOCK");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT provider_trade_no FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("MOCK-" + orderNo);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT paid_at FROM membership_order WHERE order_no = ?", LocalDateTime.class, orderNo)).isNotNull();
        // Billing 自身不再直接写入 users.member_expire_at
        assertThat(jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", Object.class, userId)).isNull();
        LocalDateTime firstExpireAt = fakeUserExpireMap.get(userId);
        assertThat(firstExpireAt).isAfter(LocalDateTime.now(BUSINESS_ZONE).plusDays(29));
        assertThat(firstExpireAt).isBefore(LocalDateTime.now(BUSINESS_ZONE).plusDays(31));
        assertThat(firstExpireAt).isAfter(beforePay);

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true))
                .andExpect(jsonPath("$.data.monthlyInterviewRemaining").value(2));
        assertThat(fakeUserExpireMap.get(userId)).isEqualTo(firstExpireAt);
        assertThat(renewalWriteCount.get()).isEqualTo(1);
    }

    /**
     * 验证本人订单历史分页接口按 user_id 严格隔离，支持状态筛选、分页与参数边界校验。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void listOrdersReturnsOnlyOwnedRecordsWithPaginationAndStatusFilter() throws Exception {
        long ownerId = insertUser("order_history_owner", "USER", null);
        long strangerId = insertUser("order_history_stranger", "USER", null);
        long adminId = insertUser("order_history_admin", "ADMIN", null);
        String ownerToken = bearer(ownerId, "order_history_owner", "USER");
        String strangerToken = bearer(strangerId, "order_history_stranger", "USER");
        String adminToken = bearer(adminId, "order_history_admin", "ADMIN");

        mockMvc.perform(get("/api/v1/membership/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String paidOrderNo = createOrder(ownerToken);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", paidOrderNo)
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk());
        String pendingOrderNo = createOrder(ownerToken);
        String strangerOrderNo = createOrder(strangerToken);

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());

        MvcResult listResult = mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.current").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andReturn();
        JsonNode records = responseJson(listResult).path("data").path("records");
        assertThat(records).hasSize(2);
        assertThat(records.get(0).path("orderNo").asText()).isEqualTo(pendingOrderNo);
        assertThat(records.get(0).path("status").asText()).isEqualTo("PENDING");
        assertThat(records.get(0).path("paidAt").isNull()).isTrue();
        assertThat(records.get(1).path("orderNo").asText()).isEqualTo(paidOrderNo);
        assertThat(records.get(1).path("status").asText()).isEqualTo("PAID");
        assertThat(records.get(1).path("paidAt").isTextual()).isTrue();
        assertThat(records.toString()).doesNotContain(strangerOrderNo);

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .param("status", "PAID"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].orderNo").value(paidOrderNo));

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .param("status", "pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].orderNo").value(pendingOrderNo));

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .param("page", "2")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].orderNo").value(paidOrderNo));

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(get("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .param("status", "INVALID"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    /**
     * 验证有效会员重复购买时经 Identity 在现有到期时间基础上继续顺延 30 天。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void secondPurchaseExtendsCurrentMembership() throws Exception {
        LocalDateTime initialExpire = LocalDateTime.now(BUSINESS_ZONE).plusDays(10);
        long userId = insertUser("membership_extend", "USER", initialExpire);
        fakeUserExpireMap.put(userId, initialExpire);
        String authorization = bearer(userId, "membership_extend", "USER");

        String firstOrder = createOrder(authorization);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", firstOrder)
                        .header("Authorization", authorization))
                .andExpect(status().isOk());
        LocalDateTime persistedFirst = fakeUserExpireMap.get(userId);
        assertThat(persistedFirst).isAfter(initialExpire.plusDays(29));

        String secondOrder = createOrder(authorization);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", secondOrder)
                        .header("Authorization", authorization))
                .andExpect(status().isOk());
        LocalDateTime persistedSecond = fakeUserExpireMap.get(userId);
        assertThat(persistedSecond).isAfter(persistedFirst.plusDays(29));
    }

    /**
     * 验证 Identity 续期失败时订单保持 PENDING 回滚，恢复后重试可正常完成支付。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void renewalFailureRollsBackOrderAndRetrySucceeds() throws Exception {
        long userId = insertUser("renewal_retry_user", "USER", null);
        String authorization = bearer(userId, "renewal_retry_user", "USER");
        String orderNo = createOrder(authorization);

        when(identityAccessClient.renewMembership(anyLong(), any(MembershipRenewalRequest.class)))
                .thenThrow(new RemoteServiceException(503, 50300, "Identity 暂不可用", "trace-503"));

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(50001));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT paid_at FROM membership_order WHERE order_no = ?", LocalDateTime.class, orderNo))
                .isNull();

        stubIdempotentRenewal();
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PAID");
    }

    /**
     * 验证匿名请求、管理员购买和注销黑名单令牌均按契约拒绝。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void authenticationAndRoleBoundariesAreEnforced() throws Exception {
        long adminId = insertUser("membership_admin", "ADMIN", null);
        String adminToken = bearer(adminId, "membership_admin", "ADMIN");
        long userId = insertUser("membership_user", "USER", null);
        String userToken = bearer(userId, "membership_user", "USER");

        mockMvc.perform(post("/api/v1/membership/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("管理员无需开通会员"));

        when(stringRedisTemplate.hasKey(anyString())).thenReturn(true);
        mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM membership_order", Integer.class)).isZero();
    }

    /**
     * 验证非法套餐、空请求体、跨用户模拟支付、未知订单和终态订单均被拒绝。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void invalidRequestsAndCrossUserPaymentsAreRejected() throws Exception {
        long ownerId = insertUser("order_owner", "USER", null);
        long strangerId = insertUser("order_stranger", "USER", null);
        String ownerToken = bearer(ownerId, "order_owner", "USER");
        String strangerToken = bearer(strangerId, "order_stranger", "USER");

        mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"yearly\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("会员套餐不存在"));
        mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("会员套餐编码不能为空"));

        String orderNo = createOrder(ownerToken);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", strangerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400))
                .andExpect(jsonPath("$.message").value("会员订单不存在"));
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", "MS-NOT-FOUND")
                        .header("Authorization", ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PENDING");

        jdbcTemplate.update("UPDATE membership_order SET status = 'CLOSED' WHERE order_no = ?", orderNo);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", ownerToken))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(50001))
                .andExpect(jsonPath("$.message").value("会员订单状态不允许支付"));
    }

    /**
     * 验证既有 BillingOrderClient 内部契约返回裸 DTO、支付时间与时区转换，未知订单返回统一 404。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void internalOrderContractReturnsBareOrderState() throws Exception {
        long userId = insertUser("contract_user", "USER", null);
        String authorization = bearer(userId, "contract_user", "USER");
        String orderNo = createOrder(authorization);

        MvcResult pendingResult = mockMvc.perform(get("/internal/v1/billing/orders/{orderNo}", orderNo))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode pending = responseJson(pendingResult);
        assertThat(pending.path("orderNo").asText()).isEqualTo(orderNo);
        assertThat(pending.path("userId").asLong()).isEqualTo(userId);
        assertThat(pending.path("status").asText()).isEqualTo("PENDING");
        assertThat(pending.path("amountFen").asInt()).isEqualTo(1990);
        assertThat(pending.has("paidAt")).isTrue();
        assertThat(pending.get("paidAt").isNull()).isTrue();
        assertThat(pending.has("data")).isFalse();

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isOk());
        MvcResult paidResult = mockMvc.perform(get("/internal/v1/billing/orders/{orderNo}", orderNo))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode paid = responseJson(paidResult);
        assertThat(paid.path("status").asText()).isEqualTo("PAID");
        assertThat(paid.path("paidAt").isTextual()).isTrue();
        assertThat(paid.path("paidAt").asText()).endsWith("Z");

        mockMvc.perform(get("/internal/v1/billing/orders/{orderNo}", "MS-NOT-FOUND"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    /**
     * 验证并发模拟支付对同一订单只续期一次，其余调用返回幂等成功。
     *
     * @throws Exception 并发执行失败时抛出
     */
    @Test
    void concurrentMockPayExtendsMembershipOnlyOnce() throws Exception {
        long userId = insertUser("concurrent_buyer", "USER", null);
        User user = userMapper.selectById(userId);
        String orderNo = membershipService.createOrder(user, "monthly").getOrderNo();
        int attempts = 6;
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch ready = new CountDownLatch(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MembershipStatusVO>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < attempts; index++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return membershipService.mockPay(user, orderNo);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<MembershipStatusVO> future : futures) {
                assertThat(future.get(15, TimeUnit.SECONDS).getMemberActive()).isTrue();
            }
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }

        LocalDateTime expireAt = fakeUserExpireMap.get(userId);
        assertThat(expireAt).isAfter(LocalDateTime.now(BUSINESS_ZONE).plusDays(29));
        assertThat(expireAt).isBefore(LocalDateTime.now(BUSINESS_ZONE).plusDays(31));
        assertThat(renewalWriteCount.get()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PAID");
    }

    /**
     * 验证健康检查和订单接口 CORS 预检可用。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void healthAndCorsPreflightAreAvailable() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("interviewstar-billing"));
        mockMvc.perform(options("/api/v1/membership/orders")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    /**
     * 配置线程安全的幂等续期 stub，模拟 Identity 服务的顺延与幂等行为。
     */
    private void stubIdempotentRenewal() {
        when(identityAccessClient.renewMembership(anyLong(), any(MembershipRenewalRequest.class)))
                .thenAnswer(invocation -> {
                    Long userId = invocation.getArgument(0);
                    MembershipRenewalRequest request = invocation.getArgument(1);
                    synchronized (fakeRenewalLog) {
                        MembershipStatusDTO existing = fakeRenewalLog.get(request.idempotencyKey());
                        if (existing != null) {
                            return existing;
                        }
                        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
                        LocalDateTime previous = fakeUserExpireMap.get(userId);
                        LocalDateTime start = previous != null && previous.isAfter(now) ? previous : now;
                        LocalDateTime expireAt = start.plusDays(request.durationDays());
                        fakeUserExpireMap.put(userId, expireAt);
                        renewalWriteCount.incrementAndGet();
                        int used = fakeUsedCountMap.getOrDefault(userId, 0);
                        Instant expireInstant = expireAt.atZone(BUSINESS_ZONE).toInstant();
                        MembershipStatusDTO dto = new MembershipStatusDTO(
                                userId,
                                true,
                                expireInstant,
                                LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1),
                                used,
                                3,
                                Math.max(3 - used, 0),
                                3,
                                false);
                        fakeRenewalLog.put(request.idempotencyKey(), dto);
                        return dto;
                    }
                });
    }

    /**
     * 创建订单并返回平台订单号。
     *
     * @param authorization Bearer 请求头
     * @return 平台订单号
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    private String createOrder(String authorization) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return responseJson(result).path("data").path("orderNo").asText();
    }

    /**
     * 插入测试用户并返回 ID。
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
     * 解析测试响应 JSON。
     *
     * @param result MockMvc 响应
     * @return JSON 根节点
     * @throws Exception 解析失败时抛出
     */
    private JsonNode responseJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
