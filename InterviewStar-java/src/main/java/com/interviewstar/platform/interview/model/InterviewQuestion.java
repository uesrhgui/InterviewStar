package com.interviewstar.platform.interview.model;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 面试题目快照实体，保存展示时题目、参考答案、回答、评分与条件追问事实。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("interview_question")
public class InterviewQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long interviewId;
    private Integer questionNo;
    private Long sourceQuestionId;
    private String sourceType;
    private String questionSnapshot;
    private String referenceSnapshot;
    private String type;
    private String difficulty;
    private String skillsJson;
    private String userAnswer;
    private BigDecimal score;
    private String scoreStatus;
    private String feedback;
    private String keyPointsHitJson;
    private String keyPointsMissedJson;
    private String followUpQuestion;
    private String followUpAnswer;
    private BigDecimal followUpScore;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    private LocalDateTime answeredAt;
}
