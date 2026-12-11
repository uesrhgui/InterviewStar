package com.interviewstar.platform.interview.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.interviewstar.platform.interview.model.InterviewQuestionVO;
import com.interviewstar.platform.interview.model.InterviewReportVO;
import com.interviewstar.platform.interview.model.InterviewSessionVO;
import com.interviewstar.platform.interview.service.InterviewExportService;
import com.interviewstar.platform.interview.service.InterviewService;
import com.interviewstar.platform.service.reports.ReportService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 面试导出实现，只使用已持久化的报告与题目快照，不重新读取当前题库。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class InterviewExportServiceImpl implements InterviewExportService {

    private final InterviewService interviewService;
    private final ReportService reportService;

    /**
     * 生成包含报告、复习计划和逐题记录的 Markdown。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     * @return Markdown 文本
     */
    @Override
    public String exportMarkdown(Long userId, Long interviewId) {
        InterviewSessionVO session = interviewService.getOwned(userId, interviewId);
        InterviewReportVO report = reportService.getOwnedReport(userId, interviewId);
        List<InterviewQuestionVO> questions = interviewService.listOwnedQuestions(userId, interviewId);

        StringBuilder markdown = new StringBuilder();
        markdown.append("# 面试报告\n\n");
        markdown.append("**岗位：** ").append(session.getPosition() == null ? "未识别" : session.getPosition()).append("\n\n");
        markdown.append("**状态：** ").append(session.getStatus()).append("\n\n");
        markdown.append("**创建时间：** ").append(session.getCreatedAt()).append("\n\n");
        markdown.append("**综合得分：** ").append(report.getOverallScore())
                .append("（").append(report.getOverallLevel() == null ? "未评级" : report.getOverallLevel()).append("）\n\n");

        if (report.getDimensionScore() != null && !report.getDimensionScore().isEmpty()) {
            markdown.append("## 能力维度\n\n| 维度 | 得分 |\n| --- | --- |\n");
            report.getDimensionScore().fields().forEachRemaining(entry -> markdown.append("| ")
                    .append(entry.getKey()).append(" | ")
                    .append(entry.getValue().asText()).append(" |\n"));
            markdown.append("\n");
        }
        appendList(markdown, "优势", report.getStrengths());
        appendList(markdown, "待提升", report.getWeaknesses());
        if (report.getReport() != null && report.getReport().hasNonNull("summary")) {
            markdown.append("## 综合评语\n\n").append(report.getReport().get("summary").asText()).append("\n\n");
        }

        JsonNode plan = report.getReviewPlan();
        if (plan != null && plan.has("study_plan") && plan.get("study_plan").isArray()) {
            markdown.append("## 复习计划\n\n");
            for (JsonNode item : plan.get("study_plan")) {
                markdown.append("### ").append(item.path("topic").asText("学习主题")).append("\n\n");
                markdown.append("**目标：** ").append(item.path("objective").asText("")).append("\n\n");
                markdown.append("**预计时间：** ").append(item.path("time_estimate").asText("待定")).append("\n\n");
                if (item.has("actions") && item.get("actions").isArray()) {
                    for (JsonNode action : item.get("actions")) {
                        markdown.append("- ").append(action.asText()).append("\n");
                    }
                    markdown.append("\n");
                }
            }
            if (plan.has("resources") && plan.get("resources").isArray() && !plan.get("resources").isEmpty()) {
                markdown.append("## 推荐资源\n\n");
                for (JsonNode resource : plan.get("resources")) {
                    markdown.append("- **").append(resource.path("title").asText("资源")).append("**");
                    if (resource.hasNonNull("url")) {
                        markdown.append("：").append(resource.get("url").asText());
                    }
                    if (resource.hasNonNull("desc")) {
                        markdown.append(" — ").append(resource.get("desc").asText());
                    }
                    markdown.append("\n");
                }
                markdown.append("\n");
            }
        }

        markdown.append("## 逐题记录\n\n");
        for (InterviewQuestionVO question : questions) {
            markdown.append("### 第 ").append(question.getQuestionNo()).append(" 题\n\n");
            markdown.append("**题目：** ").append(question.getQuestionSnapshot()).append("\n\n");
            markdown.append("**类型：** ").append(question.getType())
                    .append(" | **难度：** ").append(question.getDifficulty()).append("\n\n");
            markdown.append("**你的回答：** ").append(question.getUserAnswer() == null ? "未作答" : question.getUserAnswer()).append("\n\n");
            markdown.append("**得分：** ")
                    .append(question.getScore() == null ? "无有效评分（" + question.getScoreStatus() + "）" : question.getScore())
                    .append("\n\n");
            if (question.getFeedback() != null) {
                markdown.append("**点评：** ").append(question.getFeedback()).append("\n\n");
            }
            if (question.getFollowUpQuestion() != null) {
                markdown.append("**追问：** ").append(question.getFollowUpQuestion()).append("\n\n");
                markdown.append("**追问回答：** ").append(question.getFollowUpAnswer() == null ? "未作答" : question.getFollowUpAnswer()).append("\n\n");
            }
        }
        markdown.append("\n> 本报告基于面试时保存的题目与参考答案快照生成，题库后续编辑不会改变历史内容。\n");
        return markdown.toString();
    }

    /**
     * 追加字符串列表章节。
     *
     * @param markdown 输出
     * @param title 标题
     * @param items 列表
     */
    private void appendList(StringBuilder markdown, String title, List<String> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        markdown.append("## ").append(title).append("\n\n");
        items.forEach(item -> markdown.append("- ").append(item).append("\n"));
        markdown.append("\n");
    }
}
