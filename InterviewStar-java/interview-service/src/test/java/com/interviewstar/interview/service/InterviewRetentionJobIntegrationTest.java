package com.interviewstar.interview.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewstar.interview.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.interview.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.interview.mapper.reports.InterviewReportMapper;
import com.interviewstar.interview.service.reports.InterviewRetentionJob;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 面试数据保留期测试，验证 180 天原文清理、365 天报告与题目快照删除以及运行开关隔离。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest
@ActiveProfiles("test")
class InterviewRetentionJobIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private InterviewSessionMapper sessionMapper;
    @Autowired
    private InterviewReportMapper reportMapper;
    @Autowired
    private InterviewQuestionMapper questionMapper;

    /**
     * 清理测试表并创建一条用户记录。
     */
    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM interview_quota_usage");
        jdbcTemplate.update("DELETE FROM user_weak_point");
        jdbcTemplate.update("DELETE FROM interview_question");
        jdbcTemplate.update("DELETE FROM interview_report");
        jdbcTemplate.update("DELETE FROM interview_session");
        jdbcTemplate.update("DELETE FROM question_bank_question");
        jdbcTemplate.update("DELETE FROM question");
        jdbcTemplate.update("DELETE FROM question_bank");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("INSERT INTO users(username,password_hash,role,status) "
                + "VALUES ('retention_user','h','USER','ENABLED')");
    }

    /**
     * 验证到期会话仅清空原文，逾期报告删除并清除题目快照，未到期数据保持不变。
     */
    @Test
    void cleanupAppliesOneHundredEightyAndThreeHundredSixtyFiveDayRules() {
        long userId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM users", Long.class);
        long expiredSourceId = insertSession(userId, "敏感 JD", "敏感简历", "画像",
                LocalDateTime.now().minusDays(1));
        insertReport(expiredSourceId, LocalDateTime.now());
        insertQuestion(expiredSourceId);

        long oldReportSessionId = insertSession(userId, "保留 JD", "保留简历", "画像",
                LocalDateTime.now().plusDays(180));
        insertReport(oldReportSessionId, LocalDateTime.now().minusDays(366));
        insertQuestion(oldReportSessionId);

        long activeSessionId = insertSession(userId, "活跃 JD", "活跃简历", "画像",
                LocalDateTime.now().plusDays(180));
        insertReport(activeSessionId, LocalDateTime.now());
        insertQuestion(activeSessionId);

        new InterviewRetentionJob(sessionMapper, reportMapper, questionMapper).cleanupExpired();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT jd_text FROM interview_session WHERE id = ?", String.class, expiredSourceId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT resume_text FROM interview_session WHERE id = ?", String.class, expiredSourceId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT candidate_profile FROM interview_session WHERE id = ?", String.class, expiredSourceId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM interview_report WHERE interview_id = ?", Integer.class, expiredSourceId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_question WHERE interview_id = ?", Integer.class, expiredSourceId)).isEqualTo(1);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM interview_report WHERE interview_id = ?", Integer.class, oldReportSessionId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM interview_question WHERE interview_id = ?", Integer.class, oldReportSessionId)).isZero();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT jd_text FROM interview_session WHERE id = ?", String.class, activeSessionId)).isEqualTo("活跃 JD");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted FROM interview_report WHERE interview_id = ?", Integer.class, activeSessionId)).isZero();
    }

    /**
     * 插入面试会话并返回 ID。
     *
     * @param userId 用户 ID
     * @param jd JD 原文
     * @param resume 简历原文
     * @param profile 候选人画像
     * @param retentionExpiresAt 原文保留到期时间
     * @return 面试 ID
     */
    private long insertSession(long userId, String jd, String resume, String profile, LocalDateTime retentionExpiresAt) {
        jdbcTemplate.update("INSERT INTO interview_session(user_id,jd_text,resume_text,candidate_profile,status,"
                        + "retention_expires_at) VALUES (?, ?, ?, ?, 'COMPLETED', ?)",
                userId, jd, resume, profile, retentionExpiresAt);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM interview_session", Long.class);
    }

    /**
     * 插入报告。
     *
     * @param interviewId 面试 ID
     * @param createdAt 报告创建时间
     */
    private void insertReport(long interviewId, LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO interview_report(interview_id,overall_score,overall_level,created_at) "
                + "VALUES (?, 75, 'B', ?)", interviewId, createdAt);
    }

    /**
     * 插入题目快照。
     *
     * @param interviewId 面试 ID
     */
    private void insertQuestion(long interviewId) {
        jdbcTemplate.update("INSERT INTO interview_question(interview_id,question_no,source_type,"
                + "question_snapshot,type,difficulty,score_status) VALUES (?, 1, 'LLM', '题目', 'BASIC', 'MEDIUM', 'PENDING')",
                interviewId);
    }
}
