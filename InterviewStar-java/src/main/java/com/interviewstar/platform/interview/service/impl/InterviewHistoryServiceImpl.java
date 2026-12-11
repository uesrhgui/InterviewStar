package com.interviewstar.platform.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.interview.model.InterviewHistoryQuery;
import com.interviewstar.platform.interview.model.InterviewHistoryVO;
import com.interviewstar.platform.interview.model.InterviewQuestion;
import com.interviewstar.platform.interview.model.InterviewReport;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.interview.service.InterviewHistoryService;
import com.interviewstar.platform.mapper.interviews.InterviewQuestionMapper;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.platform.mapper.reports.InterviewReportMapper;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 面试历史查询实现，按用户隔离会话并批量汇总报告分数和题目数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class InterviewHistoryServiceImpl implements InterviewHistoryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final InterviewSessionMapper sessionMapper;
    private final InterviewReportMapper reportMapper;
    private final InterviewQuestionMapper questionMapper;

    /**
     * 查询当前用户历史摘要，默认按创建时间倒序。
     *
     * @param userId 当前用户 ID
     * @param query 筛选条件
     * @return 历史摘要分页
     */
    @Override
    public Page<InterviewHistoryVO> listOwned(Long userId, InterviewHistoryQuery query) {
        InterviewHistoryQuery effective = query == null ? new InterviewHistoryQuery() : query;
        int page = effective.getPage() <= 0 ? 1 : effective.getPage();
        int size = effective.getSize() <= 0 ? 20 : Math.min(effective.getSize(), MAX_PAGE_SIZE);
        QueryWrapper<InterviewSession> wrapper = new QueryWrapper<InterviewSession>()
                .eq("user_id", userId)
                .orderByDesc("created_at");
        if (effective.getPosition() != null && !effective.getPosition().isBlank()) {
            wrapper.like("position", effective.getPosition().trim());
        }
        if (effective.getStatus() != null && !effective.getStatus().isBlank()) {
            wrapper.eq("status", effective.getStatus().trim());
        }
        if (effective.getStartDate() != null) {
            wrapper.ge("created_at", effective.getStartDate().atStartOfDay());
        }
        if (effective.getEndDate() != null) {
            wrapper.lt("created_at", effective.getEndDate().plusDays(1).atStartOfDay());
        }
        Page<InterviewSession> sessions = sessionMapper.selectPage(new Page<>(page, size), wrapper);
        List<Long> ids = sessions.getRecords().stream().map(InterviewSession::getId).toList();
        Map<Long, InterviewReport> reports = ids.isEmpty() ? Map.of()
                : reportMapper.selectList(new QueryWrapper<InterviewReport>().in("interview_id", ids)).stream()
                .collect(Collectors.toMap(InterviewReport::getInterviewId, Function.identity(), (left, right) -> left));
        Map<Long, Long> questionCounts = ids.isEmpty() ? Map.of()
                : questionMapper.selectList(new QueryWrapper<InterviewQuestion>().in("interview_id", ids)).stream()
                .collect(Collectors.groupingBy(InterviewQuestion::getInterviewId, Collectors.counting()));

        Page<InterviewHistoryVO> result = new Page<>(sessions.getCurrent(), sessions.getSize(), sessions.getTotal());
        result.setRecords(sessions.getRecords().stream().map(session -> {
            InterviewHistoryVO view = new InterviewHistoryVO();
            view.setId(session.getId());
            view.setPosition(session.getPosition());
            view.setStatus(session.getStatus());
            view.setErrorCode(session.getErrorCode());
            view.setCreatedAt(session.getCreatedAt());
            view.setFinishedAt(session.getFinishedAt());
            view.setQuestionCount(questionCounts.getOrDefault(session.getId(), 0L).intValue());
            InterviewReport report = reports.get(session.getId());
            if (report != null) {
                view.setOverallScore(report.getOverallScore());
                view.setOverallLevel(report.getOverallLevel());
            }
            return view;
        }).toList());
        return result;
    }
}
