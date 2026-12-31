package com.interviewstar.interview.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.interviewstar.interview.security.JwtService;
import com.interviewstar.interview.security.UserPrincipal;
import java.time.LocalDateTime;
import org.hamcrest.Matchers;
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

/**
 * 面试历史、报告、Markdown 导出与薄弱点 API 集成测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InterviewHistoryReportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    private long ownerId;
    private long strangerId;
    private long completedId;
    private long terminatedId;

    /**
     * 初始化两个用户、已结束会话、报告、题目快照和薄弱点事实。
     */
    @BeforeEach
    void setUp() {
        reset(stringRedisTemplate);
        cleanDatabase();
        ownerId = insertUser("history_owner");
        strangerId = insertUser("history_stranger");
        completedId = insertSession(ownerId, "Java 后端工程师", "COMPLETED", LocalDateTime.now().minusDays(1));
        insertReport(completedId, 82, "B");
        insertQuestion(completedId, 1, "请解释 AQS", "AQS 使用同步队列", 80);
        insertQuestion(completedId, 2, "HashMap 原理", "数组链表红黑树", 84);
        terminatedId = insertSession(ownerId, "前端工程师", "TERMINATED", LocalDateTime.now().minusDays(8));
        insertReport(terminatedId, 55, "C");
        long strangerSession = insertSession(strangerId, "他人岗位", "COMPLETED", LocalDateTime.now());
        insertReport(strangerSession, 90, "A");
        insertWeakPoint(ownerId, "当前薄弱点", LocalDateTime.now().minusDays(1));
        insertWeakPoint(ownerId, "过期薄弱点", LocalDateTime.now().minusDays(31));
        insertWeakPoint(strangerId, "他人薄弱点", LocalDateTime.now());
    }

    /**
     * 验证历史列表仅返回本人记录，并支持岗位、状态和日期筛选。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void historyIsOwnerScopedAndSupportsFilters() throws Exception {
        mockMvc.perform(get("/api/v1/interviews")
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].position").exists())
                .andExpect(jsonPath("$.data.records[0].overallScore").exists())
                .andExpect(jsonPath("$.data.records[0].questionCount").exists())
                .andExpect(jsonPath("$.data.records[0].userId").doesNotExist());

        mockMvc.perform(get("/api/v1/interviews")
                        .param("position", "Java")
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].position").value("Java 后端工程师"));

        mockMvc.perform(get("/api/v1/interviews")
                        .param("status", "TERMINATED")
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].status").value("TERMINATED"));

        mockMvc.perform(get("/api/v1/interviews")
                        .param("startDate", LocalDateTime.now().minusDays(2).toLocalDate().toString())
                        .param("endDate", LocalDateTime.now().toLocalDate().toString())
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

    /**
     * 验证报告只对本人可见，导出附件保持历史快照内容，不受题库后续编辑影响。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void reportAndExportStayOwnerScopedAndSnapshotBased() throws Exception {
        mockMvc.perform(get("/api/v1/interviews/{id}/report", completedId)
                        .header("Authorization", bearer(strangerId, "history_stranger")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/interviews/{id}/report", completedId)
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(82))
                .andExpect(jsonPath("$.data.overallLevel").value("B"));

        mockMvc.perform(get("/api/v1/interviews/{id}/export", completedId)
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", Matchers.containsString("attachment")))
                .andExpect(content().string(Matchers.containsString("面试报告")))
                .andExpect(content().string(Matchers.containsString("Java 后端工程师")))
                .andExpect(content().string(Matchers.containsString("请解释 AQS")));

        mockMvc.perform(get("/api/v1/interviews/{id}/export", completedId)
                        .header("Authorization", bearer(strangerId, "history_stranger")))
                .andExpect(status().isNotFound());
    }

    /**
     * 验证题库内容更新后，历史导出仍只展示面试时冻结的题目快照。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void exportDoesNotReadEditedQuestionBankContent() throws Exception {
        long bankId = insertBank();
        long sourceQuestionId = insertSourceQuestion("原始题库题", "原始参考答案");
        jdbcTemplate.update("INSERT INTO question_bank_question(question_bank_id,question_id) VALUES (?, ?)",
                bankId, sourceQuestionId);
        long sessionId = insertSession(ownerId, "快照岗位", "COMPLETED", LocalDateTime.now());
        insertReport(sessionId, 75, "B");
        insertQuestion(sessionId, 1, "原始题库题", "原始参考答案", 75);

        jdbcTemplate.update("UPDATE question SET content = '编辑后题目', answer = '编辑后答案' WHERE id = ?",
                sourceQuestionId);

        mockMvc.perform(get("/api/v1/interviews/{id}/export", sessionId)
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("原始题库题")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("编辑后题目"))));
    }

    /**
     * 验证薄弱点接口只返回当前用户最近 30 天数据。
     *
     * @throws Exception 请求失败时抛出
     */
    @Test
    void weakPointsAreOwnerScopedAndLimitedToThirtyDays() throws Exception {
        mockMvc.perform(get("/api/v1/users/me/weak-points")
                        .header("Authorization", bearer(ownerId, "history_owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].topic").value("当前薄弱点"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_weak_point WHERE user_id = ?", Integer.class, strangerId)).isEqualTo(1);
    }

    /**
     * 验证评估报告复习计划勾选进度支持持久化回读、去重归一化、会话所有权隔离与长度校验。
     *
     * @throws Exception 请求失败时抛出
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void reportReviewProgressIsPersistedAndOwnerScoped() throws Exception {
        String ownerToken = bearer(ownerId, "history_owner");
        String strangerToken = bearer(strangerId, "history_stranger");

        mockMvc.perform(get("/api/v1/interviews/{id}/report", completedId)
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completedTopics").isArray())
                .andExpect(jsonPath("$.data.completedTopics").isEmpty());

        mockMvc.perform(put("/api/v1/interviews/{id}/report/review-progress", completedId)
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completedTopics\":[\" plan-0 \",\"plan-1\",\"plan-0\",\"\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0]").value("plan-0"))
                .andExpect(jsonPath("$.data[1]").value("plan-1"));

        mockMvc.perform(get("/api/v1/interviews/{id}/report", completedId)
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completedTopics.length()").value(2))
                .andExpect(jsonPath("$.data.completedTopics[0]").value("plan-0"))
                .andExpect(jsonPath("$.data.completedTopics[1]").value("plan-1"));

        mockMvc.perform(put("/api/v1/interviews/{id}/report/review-progress", completedId)
                        .header("Authorization", strangerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completedTopics\":[]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        long sessionWithoutReport = insertSession(ownerId, "未出报告岗位", "INTERRUPTED", LocalDateTime.now());
        mockMvc.perform(put("/api/v1/interviews/{id}/report/review-progress", sessionWithoutReport)
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completedTopics\":[\"plan-0\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));

        String overlongTopic = "x".repeat(129);
        mockMvc.perform(put("/api/v1/interviews/{id}/report/review-progress", completedId)
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completedTopics\":[\"" + overlongTopic + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    /**
     * 插入用户。
     *
     * @param account 账号
     * @return 用户 ID
     */
    private long insertUser(String account) {
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) VALUES (?, 'hash', 'USER', 'ENABLED')",
                account);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
    }

    /**
     * 插入面试会话。
     *
     * @param userId 用户 ID
     * @param position 岗位
     * @param status 状态
     * @param createdAt 创建时间
     * @return 面试 ID
     */
    private long insertSession(long userId, String position, String status, LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO interview_session(user_id,jd_text,resume_text,position,status,created_at,"
                        + "finished_at) VALUES (?, 'JD', '简历', ?, ?, ?, ?)",
                userId, position, status, createdAt, createdAt.plusMinutes(30));
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM interview_session", Long.class);
    }

    /**
     * 插入面试报告。
     *
     * @param interviewId 面试 ID
     * @param score 总分
     * @param level 等级
     */
    private void insertReport(long interviewId, int score, String level) {
        jdbcTemplate.update("INSERT INTO interview_report(interview_id,overall_score,overall_level,"
                        + "dimension_score_json,strengths_json,weaknesses_json,report_json,review_plan_json) "
                        + "VALUES (?, ?, ?, '{\"基础知识\":80}', '[\"基础扎实\"]', '[\"并发深度\"]', "
                        + "'{\"summary\":\"整体良好\"}', '{\"study_plan\":[]}')",
                interviewId, score, level);
    }

    /**
     * 插入题目快照。
     *
     * @param interviewId 面试 ID
     * @param number 题号
     * @param content 题目
     * @param answer 回答
     * @param score 分数
     */
    private void insertQuestion(long interviewId, int number, String content, String answer, int score) {
        jdbcTemplate.update("INSERT INTO interview_question(interview_id,question_no,source_type,question_snapshot,"
                        + "type,difficulty,user_answer,score,score_status,feedback) VALUES (?, ?, 'LLM', ?, "
                        + "'BASIC', 'MEDIUM', ?, ?, 'SCORED', '回答完整')",
                interviewId, number, content, answer, score);
    }

    /**
     * 插入薄弱点事实。
     *
     * @param userId 用户 ID
     * @param topic 主题
     * @param lastSeen 最近出现时间
     */
    private void insertWeakPoint(long userId, String topic, LocalDateTime lastSeen) {
        jdbcTemplate.update("INSERT INTO user_weak_point(user_id,topic,latest_score,hit_count,wrong_count,last_seen) "
                + "VALUES (?, ?, 50, 1, 1, ?)", userId, topic, lastSeen);
    }

    /**
     * 插入测试题库并返回 ID。
     *
     * @return 题库 ID
     */
    private long insertBank() {
        jdbcTemplate.update("INSERT INTO question_bank(title,owner_type,visibility,status,member_only) "
                + "VALUES ('快照题库', 'SYSTEM', 'PUBLIC', 'READY', 0)");
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question_bank", Long.class);
    }

    /**
     * 插入来源题目并返回 ID。
     *
     * @param content 题目内容
     * @param answer 参考答案
     * @return 题目 ID
     */
    private long insertSourceQuestion(String content, String answer) {
        jdbcTemplate.update("INSERT INTO question(title,content,answer,owner_type,member_only) "
                + "VALUES ('来源题', ?, ?, 'SYSTEM', 0)", content, answer);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM question", Long.class);
    }

    /**
     * 生成 Bearer 请求头。
     *
     * @param userId 用户 ID
     * @param account 账号
     * @return Bearer token
     */
    private String bearer(long userId, String account) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(userId, account, "USER"));
    }

    /**
     * 清理全部测试表。
     */
    private void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
    }
}
