package com.interviewstar.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.contracts.admin.AdminAuditClient;
import com.interviewstar.contracts.admin.AdminOperationEventDTO;
import com.interviewstar.identity.config.PlatformProperties;
import com.interviewstar.identity.security.JwtService;
import com.interviewstar.identity.security.UserPrincipal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Identity 用户与认证接口集成测试，覆盖注册、登录、JWT、注销、管理员用户管理与签到。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserControllerIntegrationTest {

    private static final String PASSWORD = "secret12";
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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformProperties properties;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private AdminAuditClient adminAuditClient;

    private ValueOperations<String, String> valueOperations;
    private Set<String> signedBits;

    /**
     * 重置 Redis 与审计替身、清空测试数据并准备签到 Bitmap 模拟状态。
     */
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        reset(stringRedisTemplate, adminAuditClient);
        jdbcTemplate.update("DELETE FROM interview_quota_reservation");
        jdbcTemplate.update("DELETE FROM membership_renewal_log");
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM user_study_goal");
        jdbcTemplate.update("DELETE FROM users");
        valueOperations = mock(ValueOperations.class);
        signedBits = new HashSet<>();
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
        when(valueOperations.getBit(anyString(), anyLong())).thenAnswer(invocation ->
                signedBits.contains(invocation.getArgument(0) + ":" + invocation.getArgument(1)));
        when(valueOperations.setBit(anyString(), anyLong(), anyBoolean())).thenAnswer(invocation -> {
            signedBits.add(invocation.getArgument(0) + ":" + invocation.getArgument(1));
            return true;
        });
        byte[] bitmap = bitmapWithDay(LocalDate.now().getDayOfYear());
        doReturn(bitmap).when(stringRedisTemplate).execute(any(RedisCallback.class));
    }

    /**
     * 验证注册返回用户 ID、BCrypt 哈希和 30 天会员赠送，并可登录查询会员状态。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void registerGiftsMembershipAndLoginReturnsJwt() throws Exception {
        MvcResult registerResult = mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "new_user",
                                "userPassword", PASSWORD,
                                "checkPassword", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isNumber())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andReturn();
        long userId = responseJson(registerResult).path("data").asLong();
        assertThat(userId).isPositive();
        String passwordHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, userId);
        assertThat(passwordHash).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, passwordHash)).isTrue();
        LocalDateTime giftExpireAt = jdbcTemplate.queryForObject(
                "SELECT member_expire_at FROM users WHERE id = ?", LocalDateTime.class, userId);
        assertThat(giftExpireAt)
                .isAfter(LocalDateTime.now(BUSINESS_ZONE).plusDays(29))
                .isBefore(LocalDateTime.now(BUSINESS_ZONE).plusDays(31));

        MvcResult loginResult = mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "new_user", "userPassword", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(userId))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").isNumber())
                .andReturn();
        String token = responseJson(loginResult).path("data").path("token").asText();
        assertThat(objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .path("data").has("password_hash")).isFalse();

        mockMvc.perform(get("/api/v1/membership/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberActive").value(true))
                .andExpect(jsonPath("$.data.unlimited").value(false))
                .andExpect(jsonPath("$.data.monthlyInterviewLimit").value(3));
    }

    /**
     * 验证两次密码不一致、缺少确认密码、过短账号和超过 BCrypt 上限均被拒绝且不建用户。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void registerValidatesPasswordConfirmationAndBcryptLimit() throws Exception {
        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "mismatch_user",
                                "userPassword", PASSWORD,
                                "checkPassword", "different12"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("两次输入的密码不一致"));

        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userAccount\":\"missing_user\",\"userPassword\":\"secret12\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("参数为空"));

        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "abc",
                                "userPassword", PASSWORD,
                                "checkPassword", PASSWORD))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("用户账号过短"));

        String tooLongPassword = "a".repeat(73);
        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "long_password",
                                "userPassword", tooLongPassword,
                                "checkPassword", tooLongPassword))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("密码 UTF-8 编码后不能超过 72 字节"));

        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
        assertThat(count).isZero();
    }

    /**
     * 验证重复账号注册被拒绝且不会覆盖已有用户。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void registerRejectsDuplicateAccount() throws Exception {
        insertUser("duplicate_user", PASSWORD, "USER", "ENABLED", null);
        mockMvc.perform(post("/api/v1/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "duplicate_user",
                                "userPassword", PASSWORD,
                                "checkPassword", PASSWORD))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("账号重复"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(1);
    }

    /**
     * 验证错误密码与封禁账号登录均返回对应错误码，且不泄露具体失败项。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void loginRejectsWrongPasswordAndBannedAccount() throws Exception {
        insertUser("login_user", PASSWORD, "USER", "ENABLED", null);
        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "login_user", "userPassword", "wrongpass"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100))
                .andExpect(jsonPath("$.message").value("用户不存在或密码错误"));

        insertUser("banned_user", PASSWORD, "BAN", "ENABLED", null);
        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "banned_user", "userPassword", PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300))
                .andExpect(jsonPath("$.message").value("账号已被封禁或禁用"));
    }

    /**
     * 验证匿名、合法令牌、禁用账号与畸形容器的认证行为。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void currentUserRequiresValidEnabledJwt() throws Exception {
        long userId = insertUser("current_user", PASSWORD, "USER", "ENABLED", null);
        String token = bearer(userId, "current_user", "USER");
        mockMvc.perform(get("/api/v1/user/get/login"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(userId))
                .andExpect(jsonPath("$.data.userRole").value("USER"));

        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", userId);
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    /**
     * 验证注销写入共享 Redis 黑名单键、旧令牌失效且新登录签发不同令牌。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void logoutRevokesTokenAndNewLoginIssuesDifferentToken() throws Exception {
        insertUser("logout_user", PASSWORD, "USER", "ENABLED", null);
        String firstToken = login("logout_user", PASSWORD);
        mockMvc.perform(post("/api/v1/user/logout")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        verify(valueOperations).set(startsWith("user:logout:"), eq("1"), any(Duration.class));

        when(stringRedisTemplate.hasKey(anyString())).thenReturn(true);
        mockMvc.perform(get("/api/v1/user/get/login")
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String secondToken = login("logout_user", PASSWORD);
        assertThat(secondToken).isNotEqualTo(firstToken);
    }

    /**
     * 验证管理员可新增、查询、分页、更新和逻辑删除用户，并上报三条审计事件。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void adminCanManageUsersAndReportsAuditEvents() throws Exception {
        long adminId = insertUser("admin_user", PASSWORD, "ADMIN", "ENABLED", null);
        String token = bearer(adminId, "admin_user", "ADMIN");
        MvcResult createResult = mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userAccount", "created_user",
                                "userName", "Created User",
                                "userRole", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();
        long createdId = responseJson(createResult).path("data").asLong();
        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, createdId);
        assertThat(passwordEncoder.matches("12345678", hash)).isTrue();

        mockMvc.perform(get("/api/v1/user/get").param("id", String.valueOf(createdId))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userAccount").value("created_user"))
                .andExpect(jsonPath("$.data.userPassword").doesNotExist());
        mockMvc.perform(get("/api/v1/user/get/vo").param("id", String.valueOf(createdId))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ENABLED"));
        mockMvc.perform(post("/api/v1/user/list/page")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current\":1,\"pageSize\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
        mockMvc.perform(post("/api/v1/user/list/page/vo")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"current\":1,\"pageSize\":10,\"userAccount\":\"created\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].userAccount").value("created_user"));
        mockMvc.perform(post("/api/v1/user/update")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("id", createdId, "userName", "Renamed", "userRole", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT nickname FROM users WHERE id = ?", String.class, createdId)).isEqualTo("Renamed");
        mockMvc.perform(post("/api/v1/user/delete")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("id", createdId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM users WHERE id = ?", Integer.class, createdId)).isEqualTo(1);

        ArgumentCaptor<AdminOperationEventDTO> captor = ArgumentCaptor.forClass(AdminOperationEventDTO.class);
        verify(adminAuditClient, times(3)).record(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(AdminOperationEventDTO::action)
                .containsExactly("CREATE", "UPDATE", "DELETE");
    }

    /**
     * 验证普通用户访问管理员接口返回 403，且管理员新增参数校验失败返回统一 400。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void adminEndpointsEnforceRoleAndValidation() throws Exception {
        long userId = insertUser("ordinary_user", PASSWORD, "USER", "ENABLED", null);
        String userToken = bearer(userId, "ordinary_user", "USER");
        mockMvc.perform(post("/api/v1/user/list/page/vo")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40101));

        long adminId = insertUser("admin_validation", PASSWORD, "ADMIN", "ENABLED", null);
        String adminToken = bearer(adminId, "admin_validation", "ADMIN");
        mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "a"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.message").value("用户账号长度应为 4 至 50 个字符"));
    }

    /**
     * 验证审计服务不可用时管理员新增用户仍成功，审计异常不会回滚业务。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void auditFailureDoesNotBlockUserCreation() throws Exception {
        long adminId = insertUser("admin_audit_failure", PASSWORD, "ADMIN", "ENABLED", null);
        String token = bearer(adminId, "admin_audit_failure", "ADMIN");
        doThrow(new RuntimeException("admin unavailable"))
                .when(adminAuditClient).record(any(AdminOperationEventDTO.class));
        mockMvc.perform(post("/api/v1/user/add")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "created_without_audit"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = 'created_without_audit'", Integer.class))
                .isEqualTo(1);
    }

    /**
     * 验证当前用户可以编辑详细资料并更新昵称头像简介，数据库字段同步变化。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void userCanEditProfileAndUpdateDisplayFields() throws Exception {
        long userId = insertUser("profile_user", PASSWORD, "USER", "ENABLED", null);
        String token = bearer(userId, "profile_user", "USER");
        mockMvc.perform(post("/api/v1/user/edit")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "phoneNumber", "13800000000",
                                "email", "profile@example.com",
                                "grade", "2026",
                                "workExperience", "3年",
                                "expertiseDirection", "Java",
                                "userName", "Profile One",
                                "userAvatar", "https://example.com/avatar.png",
                                "userProfile", "Backend developer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(post("/api/v1/user/update/my")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userName", "Profile Two",
                                "userAvatar", "https://example.com/avatar2.png",
                                "userProfile", "Senior developer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT phone_number, email, grade, work_experience, expertise_direction, "
                        + "nickname, avatar_url, profile FROM users WHERE id = ?",
                userId);
        assertThat(row.get("phone_number")).isEqualTo("13800000000");
        assertThat(row.get("email")).isEqualTo("profile@example.com");
        assertThat(row.get("nickname")).isEqualTo("Profile Two");
        assertThat(row.get("avatar_url")).isEqualTo("https://example.com/avatar2.png");
        assertThat(row.get("profile")).isEqualTo("Senior developer");
    }

    /**
     * 验证用户修改密码后旧密码失效，新密码可以重新登录。
     *
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    @Test
    void userCanUpdatePasswordAndOldPasswordStopsWorking() throws Exception {
        long userId = insertUser("password_user", PASSWORD, "USER", "ENABLED", null);
        String token = bearer(userId, "password_user", "USER");
        mockMvc.perform(post("/api/v1/user/update/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "oldPassword", PASSWORD,
                                "newPassword", "newsecret12",
                                "checkPassword", "newsecret12"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", "password_user", "userPassword", PASSWORD))))
                .andExpect(status().isUnauthorized());
        assertThat(login("password_user", "newsecret12")).isNotBlank();
    }

    /**
     * 验证签到幂等写入 Redis Bitmap 并返回已签到日期列表。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void signInIsIdempotentAndReturnsDayOfYear() throws Exception {
        long userId = insertUser("signin_user", PASSWORD, "USER", "ENABLED", null);
        String token = bearer(userId, "signin_user", "USER");
        mockMvc.perform(post("/api/v1/user/add/sign_in")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        mockMvc.perform(post("/api/v1/user/add/sign_in")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        verify(valueOperations, times(1)).setBit(anyString(), anyLong(), eq(true));
        mockMvc.perform(get("/api/v1/user/get/sign_in")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value(LocalDate.now().getDayOfYear()));
    }

    /**
     * 构造 JSON 字符串。
     *
     * @param body 请求体键值
     * @return JSON 字符串
     * @throws Exception 序列化失败时抛出
     */
    private String json(Map<String, ?> body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    /**
     * 调用登录接口并返回 JWT。
     *
     * @param account 用户账号
     * @param password 明文密码
     * @return JWT 字符串
     * @throws Exception 请求或 JSON 解析失败时抛出
     */
    private String login(String account, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userAccount", account, "userPassword", password))))
                .andExpect(status().isOk())
                .andReturn();
        return responseJson(result).path("data").path("token").asText();
    }

    /**
     * 为指定用户生成测试 JWT。
     *
     * @param userId 用户 ID
     * @param account 用户账号
     * @param role 用户角色
     * @return JWT 字符串
     */
    private String bearer(long userId, String account, String role) {
        return jwtService.generateToken(new UserPrincipal(userId, account, role));
    }

    /**
     * 插入测试用户并返回 ID。
     *
     * @param account 用户账号
     * @param password 明文密码
     * @param role 用户角色
     * @param status 用户状态
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String password, String role, String status,
                            LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status,member_expire_at) "
                        + "VALUES (?,?,?,?,?)",
                account, passwordEncoder.encode(password), role, status, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 解析 MockMvc 响应 JSON。
     *
     * @param result MockMvc 执行结果
     * @return JSON 根节点
     * @throws Exception 解析失败时抛出
     */
    private JsonNode responseJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /**
     * 构造按 Redis 位序写入指定年内日期的 Bitmap 字节数组。
     *
     * @param dayOfYear 年内第几天
     * @return Bitmap 字节数组
     */
    private byte[] bitmapWithDay(int dayOfYear) {
        byte[] bytes = new byte[dayOfYear / 8 + 1];
        bytes[dayOfYear / 8] |= (byte) (1 << (7 - dayOfYear % 8));
        return bytes;
    }
}
