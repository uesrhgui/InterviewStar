package com.interviewstar.platform.interview.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 当次面试题目视图，展示快照、回答和评分状态，不包含未公开的参考答案快照。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class InterviewQuestionVO {

    private Long id;
    private Integer questionNo;
    private Long sourceQuestionId;
    private String sourceType;
    private String questionSnapshot;
    private String type;
    private String difficulty;
    private List<String> skills;
    private String userAnswer;
    private BigDecimal score;
    private String scoreStatus;
    private String feedback;
    private List<String> keyPointsHit;
    private List<String> keyPointsMissed;
    private String followUpQuestion;
    private String followUpAnswer;
    private BigDecimal followUpScore;
    private LocalDateTime createdAt;
    private LocalDateTime answeredAt;
}
