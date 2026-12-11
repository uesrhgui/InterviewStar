package com.interviewstar.platform.interview.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 面试历史摘要视图，用于侧栏分组展示，不包含敏感原文。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class InterviewHistoryVO {

    private Long id;
    private String position;
    private String status;
    private BigDecimal overallScore;
    private String overallLevel;
    private Integer questionCount;
    private String errorCode;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
