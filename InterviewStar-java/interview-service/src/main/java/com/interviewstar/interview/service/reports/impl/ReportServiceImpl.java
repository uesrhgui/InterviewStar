package com.interviewstar.interview.service.reports.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.model.InterviewReport;
import com.interviewstar.interview.model.InterviewReportVO;
import com.interviewstar.interview.model.InterviewSession;
import com.interviewstar.interview.mapper.interviews.InterviewSessionMapper;
import com.interviewstar.interview.mapper.reports.InterviewReportMapper;
import com.interviewstar.interview.service.reports.ReportService;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 当次报告查询实现，先校验会话所有权，再读取已持久化报告和复习计划 JSON。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class ReportServiceImpl implements ReportService {

    private static final int MAX_COMPLETED_TOPICS = 100;
    private static final int MAX_TOPIC_KEY_LENGTH = 128;

    private final InterviewSessionMapper sessionMapper;
    private final InterviewReportMapper reportMapper;
    private final ObjectMapper objectMapper;

    /**
     * 查询当次报告，报告未生成或他人资源均返回明确 404。
     *
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @return 报告视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public InterviewReportVO getOwnedReport(Long userId, Long interviewId) {
        InterviewReport report = requireOwnedReport(userId, interviewId);
        InterviewReportVO view = new InterviewReportVO();
        view.setInterviewId(interviewId);
        view.setOverallScore(report.getOverallScore());
        view.setOverallLevel(report.getOverallLevel());
        view.setDimensionScore(readTree(report.getDimensionScoreJson()));
        view.setStrengths(readStringList(report.getStrengthsJson()));
        view.setWeaknesses(readStringList(report.getWeaknessesJson()));
        view.setReport(readTree(report.getReportJson()));
        view.setReviewPlan(readTree(report.getReviewPlanJson()));
        view.setCompletedTopics(readStringList(report.getCompletedTopicsJson()));
        view.setCreatedAt(report.getCreatedAt());
        return view;
    }

    /**
     * 更新当次报告的靶向复习计划完成勾选进度，校验会话归属权并持久化 JSON 数组。
     *
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @param completedTopics 已勾选完成的主题键列表
     * @return 去重归一化后的主题键列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<String> updateReviewProgress(Long userId, Long interviewId, List<String> completedTopics) {
        if (completedTopics == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "已完成复习主题列表不能为空");
        }
        if (completedTopics.size() > MAX_COMPLETED_TOPICS) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "已完成复习主题数量不能超过 100 项");
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : completedTopics) {
            if (item == null) {
                continue;
            }
            String trimmed = item.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() > MAX_TOPIC_KEY_LENGTH) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "单个复习主题标识不能超过 128 个字符");
            }
            normalized.add(trimmed);
        }

        InterviewReport report = requireOwnedReport(userId, interviewId);
        List<String> finalTopics = List.copyOf(normalized);
        final String serialized;
        try {
            serialized = objectMapper.writeValueAsString(finalTopics);
        } catch (Exception exception) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "复习进度序列化失败");
        }
        int affected = reportMapper.update(null, new UpdateWrapper<InterviewReport>()
                .eq("id", report.getId())
                .set("completed_topics_json", serialized)
                .set("updated_at", LocalDateTime.now()));
        if (affected != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "复习进度更新失败");
        }
        return finalTopics;
    }

    /**
     * 校验面试会话归属于当前用户且已生成评估报告，否则统一抛出 404。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试会话 ID
     * @return 已持久化的面试报告实体
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private InterviewReport requireOwnedReport(Long userId, Long interviewId) {
        InterviewSession session = sessionMapper.selectById(interviewId);
        if (session == null || !Objects.equals(session.getUserId(), userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        InterviewReport report = reportMapper.selectOne(new QueryWrapper<InterviewReport>()
                .eq("interview_id", interviewId).last("LIMIT 1"));
        if (report == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "报告尚未生成");
        }
        return report;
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
