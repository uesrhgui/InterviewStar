package com.interviewstar.content.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Content 内部批量题目快照契约集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContentInternalContractIntegrationTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;
    @MockitoBean
    private RedissonClient redissonClient;
    @MockitoBean
    private AdminAuditClient adminAuditClient;
    @MockitoBean
    private ChatModel chatModel;

    /**
     * 清空测试数据并重置替身。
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
    }

    /**
     * 验证内部批量查询返回裸 DTO 数组、保持请求顺序并严格执行会员、归属和题库状态过滤。
     *
     * @throws Exception 请求或解析失败时抛出
     */
    @Test
    void batchQueryReturnsOrderedBareSnapshotsAndFiltersUnauthorizedQuestions() throws Exception {
        long freeUser = insertUser("snap_free", "USER", null);
        long vipUser = insertUser("snap_vip", "USER", LocalDateTime.now(BUSINESS_ZONE).plusDays(10));
        long otherUser = insertUser("snap_other", "USER", null);

        long publicBank = insertBank("公开库", "SYSTEM", null, "PUBLIC", "READY", false);
        long vipBank = insertBank("VIP 库", "SYSTEM", null, "PUBLIC", "READY", true);
        long disabledBank = insertBank("禁用库", "USER", freeUser, "PRIVATE", "DISABLED", false);
        long ownBank = insertBank("本人库", "USER", freeUser, "PRIVATE", "READY", false);
        long otherBank = insertBank("他人库", "USER", otherUser, "PRIVATE", "READY", false);

        long qPublic = insertQuestion("公开题", "公开内容", "公开答案", "[\"Java\"]", "SYSTEM", null, false);
        long qVip = insertQuestion("VIP题", "VIP内容", "VIP答案", "[\"架构\"]", "SYSTEM", null, true);
        long qOwn = insertQuestion("本人题", "本人内容", "本人答案", "[\"笔记\"]", "USER", freeUser, false);
        long qDisabled = insertQuestion("禁用题", "禁用内容", null, null, "USER", freeUser, false);
        long qOther = insertQuestion("他人题", "他人内容", null, null, "USER", otherUser, false);

        insertRelation(publicBank, qPublic);
        insertRelation(vipBank, qVip);
        insertRelation(ownBank, qOwn);
        insertRelation(disabledBank, qDisabled);
        insertRelation(otherBank, qOther);

        String payload = "{\"userId\":" + freeUser + ",\"questionIds\":["
                + qOwn + "," + qVip + "," + qOther + "," + qDisabled + "," + qPublic + "," + qOwn + "]}";

        MvcResult freeRes = mockMvc.perform(post("/internal/v1/content/questions/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode freeArray = objectMapper.readTree(freeRes.getResponse().getContentAsString());
        assertThat(freeArray.isArray()).isTrue();
        assertThat(freeArray).hasSize(2);
        assertThat(freeArray.get(0).path("id").asLong()).isEqualTo(qOwn);
        assertThat(freeArray.get(0).path("referenceAnswer").asText()).isEqualTo("本人答案");
        assertThat(freeArray.get(1).path("id").asLong()).isEqualTo(qPublic);
        assertThat(freeArray.get(1).path("tags").get(0).asText()).isEqualTo("Java");

        // 有效会员可同时拿到公开题与 VIP 题，但仍然拿不到他人私有题
        String vipPayload = "{\"userId\":" + vipUser + ",\"questionIds\":["
                + qVip + "," + qOther + "," + qPublic + "]}";
        MvcResult vipRes = mockMvc.perform(post("/internal/v1/content/questions/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(vipPayload))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode vipArray = objectMapper.readTree(vipRes.getResponse().getContentAsString());
        assertThat(vipArray).hasSize(2);
        assertThat(vipArray.get(0).path("id").asLong()).isEqualTo(qVip);
        assertThat(vipArray.get(1).path("id").asLong()).isEqualTo(qPublic);

        // 空 ID 列表返回空数组
        MvcResult emptyRes = mockMvc.perform(post("/internal/v1/content/questions/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + freeUser + ",\"questionIds\":[]}"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(emptyRes.getResponse().getContentAsString())).isEmpty();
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
                + "VALUES (?,'hash',?,'ENABLED',?)", account, role, memberExpireAt);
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
     * @param content 内容
     * @param answer 答案
     * @param tagsJson 标签 JSON
     * @param ownerType 归属类型
     * @param ownerId 所有者 ID
     * @param memberOnly 是否会员专享
     * @return 题目 ID
     */
    private long insertQuestion(String title, String content, String answer, String tagsJson,
                                String ownerType, Long ownerId, boolean memberOnly) {
        jdbcTemplate.update("INSERT INTO question(title,content,answer,tags_json,question_type,difficulty,"
                        + "owner_type,owner_id,member_only) VALUES (?,?,?,?,'BASIC','MEDIUM',?,?,?)",
                title, content, answer, tagsJson, ownerType, ownerId, memberOnly);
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
}
