package com.interviewstar.billing.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.billing.security.JwtService;
import com.interviewstar.billing.security.UserPrincipal;
import com.interviewstar.contracts.identity.IdentityAccessClient;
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
 * 模拟支付关闭时的 Billing 服务集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest(properties = "platform.membership.mock-payment-enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MockPaymentDisabledIntegrationTest {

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

    @MockitoBean
    private IdentityAccessClient identityAccessClient;

    /**
     * 清理订单和用户数据。
     */
    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证支付关闭时订单仍可创建，但模拟支付返回 403 且不修改订单或会员状态。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void disabledMockPaymentRejectsCallbackWithoutSideEffects() throws Exception {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) "
                + "VALUES ('disabled_pay_user','hash','USER','ENABLED')");
        long userId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
        String authorization = "Bearer " + jwtService.generateToken(
                new UserPrincipal(userId, "disabled_pay_user", "USER"));

        MvcResult orderResult = mockMvc.perform(post("/api/v1/membership/orders")
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"monthly\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String orderNo = objectMapper.readTree(orderResult.getResponse().getContentAsString())
                .path("data").path("orderNo").asText();

        mockMvc.perform(post("/api/v1/membership/orders/{orderNo}/mock-pay", orderNo)
                        .header("Authorization", authorization))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101))
                .andExpect(jsonPath("$.message").value("模拟支付当前未启用"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM membership_order WHERE order_no = ?", String.class, orderNo))
                .isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", Object.class, userId)).isNull();
        verifyNoInteractions(identityAccessClient);
    }
}
