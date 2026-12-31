package com.interviewstar.content.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.content.security.JwtService;
import com.interviewstar.content.security.UserPrincipal;
import com.interviewstar.contracts.admin.AdminAuditClient;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.ai.chat.model.ChatModel;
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
 * Content 题库、题目、关系、会员权限、级联删除与审计降级集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QuestionBankAndQuestionIntegrationTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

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
    private RedissonClient redissonClient;
    @MockitoBean
    private AdminAuditClient adminAuditClient;
    @MockitoBean
    private ChatModel chatModel;

    /**
     * 清空全部 Content 测试表并重置外部替身。
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate, redissonClient, adminAuditClient, chatModel);
        jdbcTemplate.update("DELETE FROM user_question_practice");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
    }

    /**
     * 验证管理员维护官方题库与题目并上报审计，普通用户禁止写官方资源，审计失败不影响主业务。
     *
     * @throws Exception 请求或解析失败时抛出
     */
    @Test
    void adminManagesOfficialContentWithAuditAndDegradation() throws Exception {
        long adminId = insertUser("content_admin", "ADMIN", "ENABLED", null);
        long userId = insertUser("content_user", "USER", "ENABLED", null);
        String adminToken = bearer(adminId, "content_admin", "ADMIN");
        String userToken = bearer(userId, "content_user", "USER");

        MvcResult bankRes = mockMvc.perform(post("/api/v1/questionBank/add")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"官方 Java 题库\",\"description\":\"核心基础\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long bankId = objectMapper.readTree(bankRes.getResponse().getContentAsString()).path("data").asLong();

        // 审计服务异常不应回滚官方加题
        doThrow(new RuntimeException("audit down")).when(adminAuditClient).record(any());
        MvcResult qRes = mockMvc.perform(post("/api/v1/admin/question-banks/{bankId}/questions", bankId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"HashMap 原理\",\"content\":\"请说明 HashMap 扩容\",\"answer\":\"2倍扩容\",\"questionType\":\"BASIC\",\"difficulty\":\"MEDIUM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isNumber())
                .andReturn();
        long questionId = objectMapper.readTree(qRes.getResponse().getContentAsString()).path("data").asLong();

        verify(adminAuditClient, atLeastOnce()).record(any());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT event_type FROM question_index_outbox WHERE question_id = ?", String.class, questionId))
                .isEqualTo("UPSERT");

        // 匿名可浏览官方公开题库
        mockMvc.perform(get("/api/v1/question-banks").param("scope", "OFFICIAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 普通用户禁止访问官方题库加题和更新官方题库
        mockMvc.perform(post("/api/v1/admin/question-banks/{bankId}/questions", bankId)
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"越权题\",\"content\":\"越权内容\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/question-banks/{bankId}", bankId)
                        .header("Authorization", userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"篡改标题\"}"))
                .andExpect(status().isForbidden());
    }

    /**
     * 验证会员专享题库/题目对非会员返回 40301 并在免费列表中脱敏正文与答案，会员与管理员放行。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void membershipContentAccessAndMaskingRulesAreEnforced() throws Exception {
        long adminId = insertUser("vip_admin", "ADMIN", "ENABLED", null);
        long freeId = insertUser("free_reader", "USER", "ENABLED", null);
        long vipId = insertUser("vip_reader", "USER", "ENABLED",
                LocalDateTime.now(BUSINESS_ZONE).plusDays(15));

        long freeBank = insertBank("免费题库", "SYSTEM", null, "PUBLIC", "READY", false);
        long vipBank = insertBank("会员题库", "SYSTEM", null, "PUBLIC", "READY", true);
        long vipQuestion = insertQuestion("VIP 题", "机密正文", "机密答案", "SYSTEM", null, true);
        insertRelation(freeBank, vipQuestion);
        insertRelation(vipBank, vipQuestion);

        // 非会员访问会员题库详情返回 40301
        mockMvc.perform(get("/api/v1/question-banks/{bankId}/questions", vipBank)
                        .header("Authorization", bearer(freeId, "free_reader", "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        // 免费题库列表中，会员题的正文和答案被脱敏置空
        mockMvc.perform(get("/api/v1/question-banks/{bankId}/questions", freeBank)
                        .header("Authorization", bearer(freeId, "free_reader", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].accessible").value(false))
                .andExpect(jsonPath("$.data.records[0].content").doesNotExist())
                .andExpect(jsonPath("$.data.records[0].answer").doesNotExist());

        // 有效会员与管理员可正常读取完整内容
        mockMvc.perform(get("/api/v1/question-banks/{bankId}/questions", vipBank)
                        .header("Authorization", bearer(vipId, "vip_reader", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].accessible").value(true))
                .andExpect(jsonPath("$.data.records[0].content").value("机密正文"))
                .andExpect(jsonPath("$.data.records[0].answer").value("机密答案"));
        mockMvc.perform(get("/api/v1/question-banks/{bankId}/questions", vipBank)
                        .header("Authorization", bearer(adminId, "vip_admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].content").value("机密正文"));
    }

    /**
     * 验证个人题库隐私隔离、跨用户 404 以及删除题库时的级联删除与共享题保留语义。
     *
     * @throws Exception 请求或解析失败时抛出
     */
    @Test
    void personalBankPrivacyAndDeleteCascadeSemanticsWork() throws Exception {
        long ownerId = insertUser("bank_owner", "USER", "ENABLED", null);
        long otherId = insertUser("bank_other", "USER", "ENABLED", null);
        String ownerToken = bearer(ownerId, "bank_owner", "USER");
        String otherToken = bearer(otherId, "bank_other", "USER");

        long bankA = createPersonalBank(ownerToken, "个人题库 A");
        long bankB = createPersonalBank(ownerToken, "个人题库 B");
        long exclusiveQ = createPersonalQuestion(ownerToken, bankA, "独占题");
        long sharedQ = createPersonalQuestion(ownerToken, bankA, "共享题");

        // 将共享题绑定到个人题库 B
        mockMvc.perform(post("/api/v1/questionBankQuestion/add")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionBankId\":" + bankB + ",\"questionId\":" + sharedQ + "}"))
                .andExpect(status().isOk());

        // 他人访问私有题库返回 404
        mockMvc.perform(get("/api/v1/question-banks/{bankId}/questions", bankA)
                        .header("Authorization", otherToken))
                .andExpect(status().isNotFound());
        // 他人绑定关系拒绝
        mockMvc.perform(post("/api/v1/questionBankQuestion/add")
                        .header("Authorization", otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionBankId\":" + bankA + ",\"questionId\":" + exclusiveQ + "}"))
                .andExpect(status().isNotFound());

        // 删除题库 A：独占题应逻辑删除并写 DELETE outbox，共享题应保留并写 UPSERT outbox
        mockMvc.perform(delete("/api/v1/question-banks/{bankId}", bankA)
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM question WHERE id = ?", Integer.class, exclusiveQ)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM question WHERE id = ?", Integer.class, sharedQ)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_index_outbox WHERE question_id = ? AND event_type = 'DELETE'",
                Integer.class, exclusiveQ)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question_index_outbox WHERE question_id = ? AND event_type = 'UPSERT'",
                Integer.class, sharedQ)).isGreaterThanOrEqualTo(2);
    }

    /**
     * 验证归属不兼容的题库题目关系被拒绝。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void incompatibleOwnershipRelationIsRejected() throws Exception {
        long userId = insertUser("rel_user", "USER", "ENABLED", null);
        String token = bearer(userId, "rel_user", "USER");
        long personalBank = createPersonalBank(token, "个人库");
        long officialQuestion = insertQuestion("官方题", "官方正文", "官方答案", "SYSTEM", null, false);

        mockMvc.perform(post("/api/v1/questionBankQuestion/add")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionBankId\":" + personalBank + ",\"questionId\":" + officialQuestion + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    /**
     * 验证健康检查、CORS 预检、X-Trace-Id 透传、匿名写 401 与 Redis 黑名单拦截。
     *
     * @throws Exception 请求执行失败时抛出
     */
    @Test
    void healthCorsTraceIdAndBlacklistWork() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("interviewstar-content"));
        mockMvc.perform(options("/api/v1/question-banks")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
        mockMvc.perform(post("/api/v1/question-banks")
                        .header("X-Trace-Id", "content-trace-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"匿名库\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Trace-Id", "content-trace-001"))
                .andExpect(jsonPath("$.code").value(40100));

        long userId = insertUser("revoked_content", "USER", "ENABLED", null);
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(true);
        mockMvc.perform(post("/api/v1/question-banks")
                        .header("Authorization", bearer(userId, "revoked_content", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"注销库\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    /**
     * 创建个人题库并返回 ID。
     *
     * @param token Bearer token
     * @param title 标题
     * @return 题库 ID
     * @throws Exception 请求失败时抛出
     */
    private long createPersonalBank(String token, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/question-banks")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").asLong();
    }

    /**
     * 在个人题库中创建题目并返回 ID。
     *
     * @param token Bearer token
     * @param bankId 题库 ID
     * @param title 标题
     * @return 题目 ID
     * @throws Exception 请求失败时抛出
     */
    private long createPersonalQuestion(String token, long bankId, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/question-banks/{bankId}/questions", bankId)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"content\":\"正文-" + title + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").asLong();
    }

    /**
     * 插入测试用户并返回 ID。
     *
     * @param account 账号
     * @param role 角色
     * @param status 状态
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     */
    private long insertUser(String account, String role, String status, LocalDateTime memberExpireAt) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status,member_expire_at) "
                + "VALUES (?,'hash',?,?,?)", account, role, status, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入测试题库并返回 ID。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param visibility 可见性
     * @param status 状态
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     */
    private long insertBank(String title, String ownerType, Long ownerId,
                            String visibility, String status, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question_bank(title,owner_type,owner_id,visibility,status,member_only) "
                + "VALUES (?,?,?,?,?,?)", title, ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入测试题目并返回 ID。
     *
     * @param title 标题
     * @param content 正文
     * @param answer 答案
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param memberOnly 是否会员专享
     * @return 题目 ID
     */
    private long insertQuestion(String title, String content, String answer,
                                String ownerType, Long ownerId, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question(title,content,answer,question_type,difficulty,owner_type,"
                        + "owner_id,member_only) VALUES (?,?,?,'BASIC','MEDIUM',?,?,?)",
                title, content, answer, ownerType, ownerId, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
    }

    /**
     * 插入题库题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     */
    private void insertRelation(long bankId, long questionId) {
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id,question_id) VALUES (?,?)",
                bankId, questionId);
    }

    /**
     * 生成 Bearer 请求头值。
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
