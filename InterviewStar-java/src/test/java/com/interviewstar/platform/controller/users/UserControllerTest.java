package com.interviewstar.platform.controller.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.constant.RedisConstant;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.security.UserPrincipal;
import com.interviewstar.platform.service.users.UserService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 基于 Testcontainers MySQL 与 MockMvc 的认证接口集成测试，覆盖注册、登录、JWT 鉴权与权限控制。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class UserControllerTest {

    private static final String TEST_SECRET = "test-only-secret-with-at-least-32-characters";
    private static final String PASSWORD = "secret12";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("interviewstar")
            .withUsername("test")
            .withPassword("test");

    /**
     * 将 Testcontainers MySQL 的连接参数注册到 Spring 测试环境，并启用数据库迁移。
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
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UserService userService;

    /**
     * 在每个测试执行前清空 users 表；Redis 使用独立 DB 15 且不清空共享数据。
     */
    @BeforeEach
    void cleanUsers() {
        jdbcTemplate.update("DELETE FROM membership_order");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证注册成功返回用户 ID 且不签发 token，密码以 BCrypt 哈希落库，日志不输出敏感信息。
     *
     * @param output 捕获的控制台输出
     */
    @Test
    void registerHashesPasswordAndReturnsUserId(CapturedOutput output) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest("new_user", PASSWORD, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isNumber())
                .andExpect(jsonPath("$.data.token").doesNotExist())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andReturn();

        Long userId = responseJson(result).path("data").asLong();
        assertThat(userId).isPositive();
        String passwordHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE username = 'new_user'", String.class);
        assertThat(passwordHash).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, passwordHash)).isTrue();

        LocalDateTime giftExpireAt = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE username = 'new_user'", LocalDateTime.class);
        LocalDateTime lowerBound = LocalDateTime.now().plusDays(29);
        LocalDateTime upperBound = LocalDateTime.now().plusDays(31);
        assertThat(giftExpireAt).isNotNull().isBetween(lowerBound, upperBound);

        String token = login("new_user", PASSWORD);
        mockMvc.perform(get("/api/v1/membership/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true))
                .andExpect(jsonPath("$.data.unlimited").value(false))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(3));
        assertThat(output).doesNotContain(PASSWORD).doesNotContain(token);
    }

    /**
     * 验证两次输入的密码不一致时返回 400，且不会创建用户记录。
     */
    @Test
    void registerRejectsMismatchedPasswordConfirmation() throws Exception {
        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest("mismatch_user", PASSWORD, "different12")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("两次输入的密码不一致"));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = 'mismatch_user'", Integer.class);
        assertThat(count).isZero();
    }

    /**
     * 验证密码错误时返回统一的未授权提示，不暴露具体失败的凭据项。
     */
    @Test
    void loginRejectsWrongPasswordWithoutRevealingWhichCredentialFailed() throws Exception {
        register("wrong_password_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("wrong_password_user", "wrong123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("用户不存在或密码错误"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    /**
     * 验证状态为封禁（BAN）的账号登录时返回 403。
     */
    @Test
    void loginRejectsBannedAccount() throws Exception {
        insertUser("banned_user", PASSWORD, "BAN", "ENABLED");

        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("banned_user", PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300))
                .andExpect(jsonPath("$.message").value("账号已被封禁或禁用"));
    }

    /**
     * 验证未携带 JWT 访问当前用户接口时返回未登录错误。
     */
    @Test
    void missingTokenCannotReadCurrentUser() throws Exception {
        mockMvc.perform(get("/api/v1/user/get/login"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("未登录"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    /**
     * 验证携带有效 JWT 时可以读取当前用户信息。
     */
    @Test
    void validTokenReadsCurrentUser() throws Exception {
        String token = registerAndLogin("current_user", PASSWORD);

        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.userRole").value("USER"));
    }

    /**
     * 验证已过期的 JWT 被拒绝并返回登录失效提示。
     */
    @Test
    void expiredTokenIsRejected() throws Exception {
        register("expired_user", PASSWORD);
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = 'expired_user'", Long.class);
        String expiredToken = expiredToken(userId, "expired_user", "USER");

        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("登录状态无效或已过期"));
    }

    /**
     * 验证账号被禁用后，此前签发的 JWT 立即失效。
     */
    @Test
    void disablingAccountInvalidatesPreviouslyIssuedToken() throws Exception {
        String token = registerAndLogin("disabled_user", PASSWORD);
        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE username = 'disabled_user'");

        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("登录状态无效或已过期"));
    }

    /**
     * 验证注销后旧 token 立即失效，重新登录会获得不同的新 token。
     */
    @Test
    void logoutRevokesTokenAndNewLoginGetsDifferentToken() throws Exception {
        String token = registerAndLogin("logout_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        String newToken = login("logout_user", PASSWORD);
        assertThat(newToken).isNotEqualTo(token);
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());
    }

    /**
     * 验证管理员可以创建、读取、更新和删除用户，默认密码可登录且密码哈希不泄露。
     */
    @Test
    void adminCanCreateReadUpdateAndDeleteUser() throws Exception {
        String adminToken = adminToken();
        MvcResult addResult = mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "managed_user",
                                "userName", "Managed",
                                "userRole", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();
        long userId = responseJson(addResult).path("data").asLong();
        Integer giftedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id = ? AND member_expire_at IS NOT NULL",
                Integer.class, userId);
        assertThat(giftedCount).isZero();

        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("managed_user", "12345678")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/user/get")
                        .param("id", String.valueOf(userId))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userName").value("Managed"))
                .andExpect(jsonPath("$.data.userPassword").doesNotExist());
        mockMvc.perform(get("/api/v1/user/get/vo")
                        .param("id", String.valueOf(userId))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userName").value("Managed"));

        mockMvc.perform(post("/api/v1/user/update")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("id", userId, "userName", "Updated", "userRole", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(get("/api/v1/user/get")
                        .param("id", String.valueOf(userId))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.data.userName").value("Updated"));
        mockMvc.perform(post("/api/v1/user/delete")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("id", userId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(get("/api/v1/user/get")
                        .param("id", String.valueOf(userId))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    /**
     * 验证普通用户不能调用管理员新增用户接口。
     */
    @Test
    void ordinaryUserCannotUseAdminEndpoints() throws Exception {
        String token = registerAndLogin("ordinary_admin_test", PASSWORD);

        mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "forbidden_user"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101));
    }

    /**
     * 验证用户修改密码后旧密码失效、新密码可以登录。
     */
    @Test
    void userCanUpdatePassword() throws Exception {
        String token = registerAndLogin("password_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/update/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "oldPassword", PASSWORD,
                                "newPassword", "newpass123",
                                "checkPassword", "newpass123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("password_user", PASSWORD)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("password_user", "newpass123")))
                .andExpect(status().isOk());
    }

    /**
     * 验证重复签到仍只保留当天一条记录，并可读取年度签到日期。
     */
    @Test
    void signInIsIdempotentAndReturnsDays() throws Exception {
        String token = registerAndLogin("signin_user", PASSWORD);
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = 'signin_user'", Long.class);
        stringRedisTemplate.delete(RedisConstant.getUserSignInRedisKey(LocalDate.now().getYear(), userId));

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/user/add/sign_in")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value(true));
        }
        mockMvc.perform(get("/api/v1/user/get/sign_in")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0]").value(LocalDate.now().getDayOfYear()));
    }

    /**
     * 验证注册请求缺少确认密码时返回 400，且不会创建用户记录。
     */
    @Test
    void registerRequiresPasswordConfirmation() throws Exception {
        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("missing_confirmation_user", PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("参数为空"));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = 'missing_confirmation_user'", Integer.class);
        assertThat(count).isZero();
    }

    /**
     * 验证密码 UTF-8 编码恰好为 72 字节时注册成功。
     */
    @Test
    void registerAcceptsPasswordAt72Utf8Bytes() throws Exception {
        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest("boundary_user", "a".repeat(72), "a".repeat(72))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    /**
     * 验证密码 UTF-8 编码超过 72 字节时返回 400，且不写入用户记录。
     */
    @Test
    void registerRejectsPasswordOver72Utf8Bytes() throws Exception {
        String password = "密".repeat(24) + "a";

        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest("over_boundary_user", password, password)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("密码 UTF-8 编码后不能超过 72 字节"));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = 'over_boundary_user'", Integer.class);
        assertThat(count).isZero();
    }

    /**
     * 验证登录不会因 BCrypt 的 72 字节截断而接受仅后缀不同的多字节密码。
     */
    @Test
    void loginDoesNotIgnoreDifferentMultibytePasswordSuffix() throws Exception {
        String registeredPassword = "密".repeat(24);
        register("multibyte_user", registeredPassword);

        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("multibyte_user", "密".repeat(25))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("用户不存在或密码错误"));
    }

    /**
     * 验证使用合法凭据登录成功并返回 JWT。
     */
    @Test
    void loginReturnsTokenForValidCredentials() throws Exception {
        register("valid_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest("valid_user", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.userRole").value("USER"));
    }

    /**
     * 验证重复用户名注册返回 400 及“账号重复”提示。
     */
    @Test
    void duplicateUsernameIsRejected() throws Exception {
        register("duplicate_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest("duplicate_user", PASSWORD, PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("账号重复"));
    }

    /**
     * 验证格式非法的 JWT 被拒绝并返回登录失效提示。
     */
    @Test
    void malformedTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("登录状态无效或已过期"));
    }

    /**
     * 验证普通用户访问管理员端点时返回无权限。
     */
    @Test
    void ordinaryUserCannotAccessAdminEndpoint() throws Exception {
        String token = registerAndLogin("ordinary_user", PASSWORD);

        mockMvc.perform(get("/api/v1/admin/test-only")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101))
                .andExpect(jsonPath("$.message").value("无权限"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    /**
     * 验证管理员可以访问管理员端点并得到成功响应。
     */
    @Test
    void adminCanAccessAdminEndpoint() throws Exception {
        insertUser("admin_user", PASSWORD, "ADMIN", "ENABLED");
        String token = login("admin_user", PASSWORD);

        mockMvc.perform(get("/api/v1/admin/test-only")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("ok"));
    }

    /**
     * 验证管理员可以按当前数据库字段分页查询，并将旧 createTime 排序属性映射到 created_at。
     */
    @Test
    void adminCanPageUsers() throws Exception {
        String adminToken = adminToken();
        register("page_user", PASSWORD);
        register("second_user", PASSWORD);
        jdbcTemplate.update("UPDATE users SET nickname = 'Page Nick', created_at = '2026-01-02' WHERE username = 'page_user'");
        jdbcTemplate.update("UPDATE users SET nickname = 'Page Other', created_at = '2026-01-01' WHERE username = 'second_user'");
        String query = json(Map.of(
                "userRole", "USER",
                "userName", "Page",
                "sortField", "createTime",
                "sortOrder", "ascend",
                "current", 1,
                "pageSize", 10));

        mockMvc.perform(post("/api/v1/user/list/page")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].userAccount").value("second_user"))
                .andExpect(jsonPath("$.data.records[0].userName").value("Page Other"))
                .andExpect(jsonPath("$.data.records[0].userPassword").doesNotExist());
        mockMvc.perform(post("/api/v1/user/list/page/vo")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].userAccount").value("second_user"))
                .andExpect(jsonPath("$.data.records[0].status").value("ENABLED"))
                .andExpect(jsonPath("$.data.records[0].userName").value("Page Other"));
    }

    /**
     * 验证管理员可按账号筛选用户，并在全局异常处理链路中获得统一校验响应。
     */
    @Test
    void adminCanSearchByAccountAndReceivesUnifiedValidationError() throws Exception {
        String adminToken = adminToken();
        register("account_search_user", PASSWORD);
        register("other_search_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/list/page/vo")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "account_search",
                                "current", 1,
                                "pageSize", 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].userAccount").value("account_search_user"))
                .andExpect(jsonPath("$.data.records[0].status").value("ENABLED"));

        mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userName", "缺少账号"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("用户账号不能为空"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    /**
     * 验证用户可以通过 update/my 和 edit 修改自己的资料。
     */
    @Test
    void userCanEditOwnProfile() throws Exception {
        String token = registerAndLogin("profile_user", PASSWORD);

        mockMvc.perform(post("/api/v1/user/update/my")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userName", "NewNick", "userProfile", "New profile"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(post("/api/v1/user/edit")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userName", "EditedNick", "email", "user@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userName").value("EditedNick"))
                .andExpect(jsonPath("$.data.email").value("user@example.com"));
    }

    /**
     * 验证普通用户即使已登录也不能访问未显式开放的 Actuator metrics 端点。
     */
    @Test
    void ordinaryUserCannotAccessActuatorMetrics() throws Exception {
        String token = registerAndLogin("metrics_user", PASSWORD);

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101));
    }

    /**
     * 验证逻辑删除账号仍受数据库唯一键保护，重复注册返回“账号重复”而非系统错误。
     */
    @Test
    void deletedAccountCannotBeRegisteredAgain() throws Exception {
        register("deleted_user", PASSWORD);
        jdbcTemplate.update("UPDATE users SET deleted = 1 WHERE username = 'deleted_user'");

        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest("deleted_user", PASSWORD, PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("账号重复"));
    }

    /**
     * 验证旧 UserService.isAdmin(HttpServletRequest) 契约根据当前管理员主体返回 true。
     */
    @Test
    void isAdminRequestUsesCurrentPrincipal() throws Exception {
        insertUser("admin_user", PASSWORD, "ADMIN", "ENABLED");
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = 'admin_user'", Long.class);
        User user = userService.getById(userId);
        UserPrincipal principal = new UserPrincipal(user.getId(), user.getUserAccount(), user.getUserRole());
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(principal, null, "ROLE_ADMIN"));
        try {
            Method method = userService.getClass().getMethod("isAdmin", jakarta.servlet.http.HttpServletRequest.class);
            Object result = method.invoke(userService, new MockHttpServletRequest());
            assertThat(result).isEqualTo(true);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 注册指定用户并返回新用户 ID。
     *
     * @param username 用户账号
     * @param password 明文密码
     * @return 新用户 ID
     */
    private long register(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userRegisterRequest(username, password, password)))
                .andExpect(status().isOk())
                .andReturn();
        return responseJson(result).path("data").asLong();
    }

    /**
     * 先注册用户，再使用相同凭据登录并返回 JWT。
     *
     * @param username 用户账号
     * @param password 明文密码
     * @return 登录成功后签发的 JWT
     */
    private String registerAndLogin(String username, String password) throws Exception {
        register(username, password);
        return login(username, password);
    }

    /**
     * 使用指定凭据登录并返回响应中的 JWT。
     *
     * @param username 用户名
     * @param password 明文密码
     * @return 登录成功后签发的 JWT
     */
    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userLoginRequest(username, password)))
                .andExpect(status().isOk())
                .andReturn();
        return responseJson(result).path("data").path("token").asText();
    }

    /**
     * 创建管理员并返回管理员 JWT。
     *
     * @return 管理员 JWT
     */
    private String adminToken() throws Exception {
        insertUser("admin_user", PASSWORD, "ADMIN", "ENABLED");
        return login("admin_user", PASSWORD);
    }

    /**
     * 将测试对象序列化为 JSON 请求体。
     *
     * @param value 请求对象
     * @return JSON 字符串
     */
    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    /**
     * 将用户名和密码序列化为登录请求体 JSON。
     *
     * @param username 用户名
     * @param password 明文密码
     * @return 请求体 JSON 字符串
     */
    private String userLoginRequest(String username, String password) throws Exception {
        return objectMapper.writeValueAsString(new UserLoginRequest(username, password));
    }

    /**
     * 将用户名、密码和确认密码序列化为注册请求体 JSON。
     *
     * @param username 用户名
     * @param password 明文密码
     * @param confirmPassword 确认密码
     * @return 注册请求体 JSON 字符串
     */
    private String userRegisterRequest(String username, String password, String confirmPassword) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "userAccount", username,
                "userPassword", password,
                "checkPassword", confirmPassword));
    }

    /**
     * 将 MockMvc 响应体解析为 JSON 树。
     *
     * @param result 请求执行结果
     * @return 响应体对应的 JSON 树
     */
    private JsonNode responseJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    /**
     * 直接向 users 表插入指定角色和状态的用户，密码以 BCrypt 哈希存储。
     *
     * @param username 用户名
     * @param password 明文密码
     * @param role 角色
     * @param status 账号状态
     */
    private void insertUser(String username, String password, String role, String status) {
        String hash = new BCryptPasswordEncoder().encode(password);
        jdbcTemplate.update("""
                        INSERT INTO users (username, password_hash, role, status)
                        VALUES (?, ?, ?, ?)
                        """, username, hash, role, status);
    }

    /**
     * 构造一个已过期一小时、使用测试密钥签名的 JWT。
     *
     * @param userId 用户主键
     * @param username 用户名
     * @param role 角色
     * @return 过期 JWT
     */
    private String expiredToken(Long userId, String username, String role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("username", username)
                .claim("role", role)
                .issuedAt(Date.from(now.minusSeconds(7200)))
                .expiration(Date.from(now.minusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    /**
     * 为权限测试提供仅存在于测试上下文的测试端点配置。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class TestEndpointConfiguration {

        /**
         * 注册测试用管理员端点控制器 Bean。
         *
         * @return 测试控制器实例
         */
        @Bean
        TestAdminController testAdminController() {
            return new TestAdminController();
        }
    }

    /**
     * 仅用于测试管理员权限的最小 REST 控制器。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @RestController
    static class TestAdminController {

        /**
         * 管理员测试端点，返回固定的成功状态。
         *
         * @return 统一响应结构包裹的固定结果
         */
        @GetMapping("/api/v1/admin/test-only")
        BaseResponse<Map<String, String>> adminOnly() {
            return ResultUtils.success(Map.of("status", "ok"));
        }
    }

    /**
     * 用户登录请求体。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private record UserLoginRequest(String userAccount, String userPassword) {
    }
}
