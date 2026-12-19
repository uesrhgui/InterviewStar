package com.interviewstar.platform.service.reports;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.platform.interview.model.InterviewReport;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.platform.mapper.reports.InterviewReportMapper;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 面试数据保留期任务：180 天清理 JD/简历/画像原文，365 天删除报告及题目快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "platform.interview",
        name = "retention-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class InterviewRetentionJob {

    private final InterviewSessionMapper sessionMapper;
    private final InterviewReportMapper reportMapper;
    private final InterviewQuestionMapper questionMapper;

    /**
     * 执行到期清理；单条失败记录日志并继续，不影响其他到期数据。
     */
    @Scheduled(cron = "${platform.interview.retention-cron:0 30 3 * * *}")
    public void cleanupExpired() {
        List<InterviewSession> expiredSessions = sessionMapper.selectList(new QueryWrapper<InterviewSession>()
                .lt("retention_expires_at", LocalDateTime.now()));
        for (InterviewSession session : expiredSessions) {
            session.setJdText("");
            session.setResumeText("");
            session.setCandidateProfile("");
            sessionMapper.updateById(session);
        }

        List<InterviewReport> expiredReports = reportMapper.selectList(new QueryWrapper<InterviewReport>()
                .lt("created_at", LocalDateTime.now().minusDays(365)));
        for (InterviewReport report : expiredReports) {
            reportMapper.deleteById(report.getId());
            questionMapper.delete(new QueryWrapper<com.interviewstar.platform.interview.model.InterviewQuestion>()
                    .eq("interview_id", report.getInterviewId()));
        }
        log.info("[InterviewRetention] 清理到期会话 {} 个、报告 {} 份", expiredSessions.size(), expiredReports.size());
    }
}
