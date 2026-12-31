package com.interviewstar.content.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 刷题掌握度、收藏夹、错题本与单题 Markdown 笔记接口集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PracticeControllerIntegrationTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private MockMvc mockMvc;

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
     * 清空测试表并重置外部依赖替身。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate, redissonClient, adminAuditClient, chatModel);
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
        jdbcTemplate.update("DELETE FROM user_question_practice");
        jdbcTemplate.update("DELETE FROM question_index_outbox");
        jdbcTemplate.update("DELETE FROM question_import_task");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }

    /**
     * 验证单题部分幂等更新、全局汇总、批量状态投影、收藏/错题 JOIN 分页以及逻辑删除题目自动剔除。
     *
     * @throws Exception 请求执行异常
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void practiceLifecycleSummaryBatchQueryAndCollectionsJoinWork() throws Exception {
        long userId = insertUser("practice_user", "USER", null);
        String token = bearer(userId, "practice_user", "USER");

        long freeBank = insertBank("Java 核心题库", "SYSTEM", null, "PUBLIC", "READY", false);
        long q1 = insertQuestion("Redis 跳表原理", "跳表正文", "跳表答案", "SYSTEM", null, false,
                "[\"Redis\",\"数据结构\"]");
        long q2 = insertQuestion("AQS 独占锁唤醒机制", "AQS 正文", "AQS 答案", "SYSTEM", null, false,
                "[\"JUC\",\"并发\"]");
        insertRelation(freeBank, q1);
        insertRelation(freeBank, q2);

        // 匿名访问被 401 拒绝
        mockMvc.perform(get("/api/v1/practice/summary"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        // 初始查询为空状态且不写脏数据
        mockMvc.perform(get("/api/v1/practice/questions/{id}", q1)
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(false))
                .andExpect(jsonPath("$.data.mistake").value(false))
                .andExpect(jsonPath("$.data.mastery").value("UNSEEN"))
                .andExpect(jsonPath("$.data.hasNote").value(false))
                .andExpect(jsonPath("$.data.noteContent").value(""));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_question_practice", Integer.class)).isZero();

        // 分步部分更新 q1：先收藏并标记已掌握，再补充笔记（不丢失前一步的收藏与掌握度）
        mockMvc.perform(put("/api/v1/practice/questions/{id}", q1)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"favorited\":true,\"mastery\":\"mastered\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(true))
                .andExpect(jsonPath("$.data.mastery").value("MASTERED"));

        mockMvc.perform(put("/api/v1/practice/questions/{id}", q1)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"noteContent\":\"## 个人总结\\n跳表时间复杂度 O(logN)\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(true))
                .andExpect(jsonPath("$.data.mastery").value("MASTERED"))
                .andExpect(jsonPath("$.data.hasNote").value(true))
                .andExpect(jsonPath("$.data.noteContent").value("## 个人总结\n跳表时间复杂度 O(logN)"));

        // 更新 q2 为错题 + 待强化
        mockMvc.perform(put("/api/v1/practice/questions/{id}", q2)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mistake\":true,\"mastery\":\"REVIEW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mistake").value(true))
                .andExpect(jsonPath("$.data.mastery").value("REVIEW"));

        // 验证全局 summary 统计
        mockMvc.perform(get("/api/v1/practice/summary")
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.masteredCount").value(1))
                .andExpect(jsonPath("$.data.reviewCount").value(1))
                .andExpect(jsonPath("$.data.favoriteCount").value(1))
                .andExpect(jsonPath("$.data.mistakeCount").value(1))
                .andExpect(jsonPath("$.data.noteCount").value(1));

        // 验证批量状态查询
        mockMvc.perform(post("/api/v1/practice/states/query")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionIds\":[" + q1 + "," + q2 + ",99999]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        // 验证收藏夹分页 JOIN 真实标题、标签与关联题库 ID，支持关键词搜索
        mockMvc.perform(get("/api/v1/practice/collections")
                        .header("Authorization", token)
                        .param("type", "FAVORITE")
                        .param("keyword", "跳表"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].questionId").value(q1))
                .andExpect(jsonPath("$.data.records[0].title").value("Redis 跳表原理"))
                .andExpect(jsonPath("$.data.records[0].bankId").value(freeBank))
                .andExpect(jsonPath("$.data.records[0].accessible").value(true))
                .andExpect(jsonPath("$.data.records[0].hasNote").value(true))
                .andExpect(jsonPath("$.data.records[0].tags[0]").value("Redis"));

        // 当 q2 被逻辑删除后，错题本与 summary 自动剔除该失效题目
        jdbcTemplate.update("UPDATE question SET deleted = 1 WHERE id = ?", q2);
        mockMvc.perform(get("/api/v1/practice/collections")
                        .header("Authorization", token)
                        .param("type", "MISTAKE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/practice/summary")
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mistakeCount").value(0))
                .andExpect(jsonPath("$.data.reviewCount").value(0));
    }

    /**
     * 验证他人私有题目读写返回 404，非会员对未解锁 VIP 题允许收藏但禁止写入笔记（返回 40301），会员放行。
     *
     * @throws Exception 请求执行异常
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void permissionAndMembershipNoteBoundariesAreEnforced() throws Exception {
        long ownerId = insertUser("private_owner", "USER", null);
        long freeUserId = insertUser("free_practicer", "USER", null);
        long vipUserId = insertUser("vip_practicer", "USER", LocalDateTime.now(BUSINESS_ZONE).plusDays(20));
        String freeToken = bearer(freeUserId, "free_practicer", "USER");
        String vipToken = bearer(vipUserId, "vip_practicer", "USER");

        long privateBank = insertBank("他人私有库", "USER", ownerId, "PRIVATE", "READY", false);
        long privateQuestion = insertQuestion("他人私密面经题", "私密正文", "私密答案",
                "USER", ownerId, false, "[]");
        insertRelation(privateBank, privateQuestion);

        long freeBank = insertBank("公开题库", "SYSTEM", null, "PUBLIC", "READY", false);
        long vipQuestion = insertQuestion("VIP 架构真题", "VIP 正文", "VIP 答案",
                "SYSTEM", null, true, "[\"架构\"]");
        insertRelation(freeBank, vipQuestion);

        // 访问或更新他人私有题返回 404
        mockMvc.perform(get("/api/v1/practice/questions/{id}", privateQuestion)
                        .header("Authorization", freeToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
        mockMvc.perform(put("/api/v1/practice/questions/{id}", privateQuestion)
                        .header("Authorization", freeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"favorited\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        // 非会员在免费题库列表中可收藏 VIP 题（收藏夹中 accessible=false），但写入笔记返回 40301
        mockMvc.perform(put("/api/v1/practice/questions/{id}", vipQuestion)
                        .header("Authorization", freeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"favorited\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorited").value(true));

        mockMvc.perform(get("/api/v1/practice/collections")
                        .header("Authorization", freeToken)
                        .param("type", "FAVORITE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].accessible").value(false))
                .andExpect(jsonPath("$.data.records[0].memberOnly").value(true));

        mockMvc.perform(put("/api/v1/practice/questions/{id}", vipQuestion)
                        .header("Authorization", freeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"noteContent\":\"试图绕过会员写笔记\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        // 有效会员可正常在 VIP 题上保存笔记
        mockMvc.perform(put("/api/v1/practice/questions/{id}", vipQuestion)
                        .header("Authorization", vipToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"noteContent\":\"VIP 会员笔记\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasNote").value(true));
    }

    /**
     * 插入测试用户并返回主键 ID。
     *
     * @param account 账号
     * @param role 角色
     * @param memberExpireAt 会员到期时间
     * @return 用户 ID
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private long insertUser(String account, String role, LocalDateTime memberExpireAt) {
        jdbcTemplate.update(
                "INSERT INTO users(username,password_hash,role,status,member_expire_at) VALUES (?,'hash',?,'ENABLED',?)",
                account, role, memberExpireAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入测试题库并返回主键 ID。
     *
     * @param title 标题
     * @param ownerType 归属类型
     * @param ownerId 归属用户
     * @param visibility 可见性
     * @param status 状态
     * @param memberOnly 是否会员专享
     * @return 题库 ID
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private long insertBank(String title, String ownerType, Long ownerId,
                            String visibility, String status, boolean memberOnly) {
        jdbcTemplate.update(
                "INSERT INTO question_bank(title,owner_type,owner_id,visibility,status,member_only) VALUES (?,?,?,?,?,?)",
                title, ownerType, ownerId, visibility, status, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入测试题目并返回主键 ID。
     *
     * @param title 标题
     * @param content 正文
     * @param answer 答案
     * @param ownerType 归属类型
     * @param ownerId 归属用户
     * @param memberOnly 是否会员专享
     * @param tagsJson 标签 JSON
     * @return 题目 ID
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private long insertQuestion(String title, String content, String answer,
                                String ownerType, Long ownerId, boolean memberOnly, String tagsJson) {
        jdbcTemplate.update(
                "INSERT INTO question(title,content,answer,tags_json,question_type,difficulty,owner_type,owner_id,member_only) "
                        + "VALUES (?,?,?,?, 'BASIC', 'MEDIUM', ?, ?, ?)",
                title, content, answer, tagsJson, ownerType, ownerId, memberOnly);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
    }

    /**
     * 绑定题库与题目关系。
     *
     * @param bankId 题库 ID
     * @param questionId 题目 ID
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private void insertRelation(long bankId, long questionId) {
        jdbcTemplate.update(
                "INSERT INTO question_bank_question(question_bank_id,question_id) VALUES (?,?)",
                bankId, questionId);
    }

    /**
     * 生成测试 Bearer 认证头。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @param role 角色
     * @return Bearer token
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private String bearer(long userId, String account, String role) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, role));
    }
}
