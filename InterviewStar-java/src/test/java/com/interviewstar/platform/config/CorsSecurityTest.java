package com.interviewstar.platform.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * CORS 安全回归测试，验证允许本地前端来源并拒绝任意外部来源。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CorsSecurityTest {

    private static final String SECRET = "test-only-secret-with-at-least-32-characters";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar").withUsername("test").withPassword("test")
            .withCommand("mysqld --log-bin-trust-function-creators=1");

    /**
     * 注册测试数据库和 Redis。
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

    /**
     * 验证本地前端来源可通过 CORS，外部来源被拒绝且不进入业务逻辑。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void allowsLocalFrontendOriginAndRejectsForeignOrigin() throws Exception {
        mockMvc.perform(post("/api/v1/user/login")
                        .header("Origin", "http://127.0.0.1:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userAccount\":\"nobody\",\"userPassword\":\"secret12\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/user/login")
                        .header("Origin", "https://evil.example.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userAccount\":\"nobody\",\"userPassword\":\"secret12\"}"))
                .andExpect(status().isForbidden());
    }
}
