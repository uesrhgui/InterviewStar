package com.interviewstar.interview.model;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 当次面试报告视图，包含结构化评估与复习计划，不提供历史列表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class InterviewReportVO {

    private Long interviewId;
    private BigDecimal overallScore;
    private String overallLevel;
    private JsonNode dimensionScore;
    private List<String> strengths;
    private List<String> weaknesses;
    private JsonNode report;
    private JsonNode reviewPlan;
    private List<String> completedTopics;
    private LocalDateTime createdAt;
}
