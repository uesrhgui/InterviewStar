package com.interviewstar.platform.service.reports.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.interview.model.InterviewReport;
import com.interviewstar.platform.interview.model.InterviewReportVO;
import com.interviewstar.platform.interview.model.InterviewSession;
import com.interviewstar.platform.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.platform.mapper.reports.InterviewReportMapper;
import com.interviewstar.platform.service.reports.ReportService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 当次报告查询实现，先校验会话所有权，再读取已持久化报告和复习计划 JSON。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class ReportServiceImpl implements ReportService {

    private final InterviewSessionMapper sessionMapper;
    private final InterviewReportMapper reportMapper;
    private final ObjectMapper objectMapper;

    /**
     * 查询当次报告，报告未生成或他人资源均返回明确 404。
     *
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @return 报告视图
     */
    @Override
    public InterviewReportVO getOwnedReport(Long userId, Long interviewId) {
        InterviewSession session = sessionMapper.selectById(interviewId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        InterviewReport report = reportMapper.selectOne(new QueryWrapper<InterviewReport>()
                .eq("interview_id", interviewId).last("LIMIT 1"));
        if (report == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "报告尚未生成");
        }
        InterviewReportVO view = new InterviewReportVO();
        view.setInterviewId(interviewId);
        view.setOverallScore(report.getOverallScore());
        view.setOverallLevel(report.getOverallLevel());
        view.setDimensionScore(readTree(report.getDimensionScoreJson()));
        view.setStrengths(readStringList(report.getStrengthsJson()));
        view.setWeaknesses(readStringList(report.getWeaknessesJson()));
        view.setReport(readTree(report.getReportJson()));
        view.setReviewPlan(readTree(report.getReviewPlanJson()));
        view.setCreatedAt(report.getCreatedAt());
        return view;
    }

    /**
     * 读取 JSON 树，空值返回 null。
     *
     * @param json JSON 文本
     * @return JSON 节点
     */
    private com.fasterxml.jackson.databind.JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "报告格式异常");
        }
    }

    /**
     * 读取字符串数组。
     *
     * @param json JSON 文本
     * @return 字符串列表
     */
    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<>() {
            });
        } catch (Exception exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "报告格式异常");
        }
    }
}
