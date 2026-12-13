package com.interviewstar.platform.controller.membership;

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
 * 会员接口集成测试，验证会员状态、模拟支付幂等、有效期顺延和管理员不限额度。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MembershipControllerTest {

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
        registry.add("platform.membership.mock-payment-enabled", () -> true);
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
     * 清理会员订单、额度、面试和用户数据。
     */
    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证普通用户开通会员后额度从 1 提升到 3，重复模拟支付保持幂等。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void ordinaryUserCanPurchaseAndMockPaymentIsIdempotent() throws Exception {
        long userId = insertUser("membership_buyer", "USER", null);
        String authorization = bearer(userId, "membership_buyer", "USER");

        mockMvc.perform(get("/api/v1/membership/me").header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(false))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(1))
                .andExpect(jsonPath("$.data.memberMonthlyInterviews").value(3));

        String orderResponse = mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.amountFen").value(1990))
                .andReturn().getResponse().getContentAsString();
        String orderNo = responseJson(orderResponse).path("data").path("orderNo").asText();

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(3));
        LocalDateTime firstExpireAt = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId))
                .isEqualTo(firstExpireAt);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PAID");
    }

    /**
     * 验证重复购买在当前会员到期时间上顺延 30 天。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void secondPurchaseExtendsCurrentMembership() throws Exception {
        long userId = insertUser("membership_extend", "USER", LocalDateTime.now().plusDays(10));
        String authorization = bearer(userId, "membership_extend", "USER");

        String firstOrder = createOrder(authorization);
        LocalDateTime firstExpire = LocalDateTime.now().plusDays(40);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", firstOrder)
                        .header("Authorization", authorization))
                .andExpect(status().isOk());
        LocalDateTime persistedFirst = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(persistedFirst).isAfter(firstExpire.minusMinutes(1));

        String secondOrder = createOrder(authorization);
        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", secondOrder)
                        .header("Authorization", authorization))
                .andExpect(status().isOk());
        LocalDateTime persistedSecond = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(persistedSecond).isAfter(persistedFirst.plusDays(29));
    }

    /**
     * 验证管理员状态返回不限次数且不能创建会员订单。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void administratorIsUnlimitedAndCannotPurchase() throws Exception {
        long adminId = insertUser("membership_admin", "ADMIN", null);
        String authorization = bearer(adminId, "membership_admin", "ADMIN");

        mockMvc.perform(get("/api/v1/membership/me").header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unlimited").value(true))
                .andExpect(jsonPath("$.data.monthlyInterviewRemaining").value(-1));
        mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isBadRequest());
    }

    /**
     * 创建一笔月度会员订单并返回订单号。
     *
     * @param authorization Bearer 请求头
     * @return 平台订单号
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    private String createOrder(String authorization) throws Exception {
        String response = mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return responseJson(response).path("data").path("orderNo").asText();
    }

    /**
     * 插入测试用户，可指定会员到期时间。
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
     * 解析统一响应 JSON。
     *
     * @param response JSON 文本
     * @return JSON 根节点
     * @throws Exception 解析失败时抛出
     */
    private JsonNode responseJson(String response) throws Exception {
        return objectMapper.readTree(response);
    }
}
