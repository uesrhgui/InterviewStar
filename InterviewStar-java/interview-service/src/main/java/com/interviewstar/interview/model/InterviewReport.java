package com.interviewstar.interview.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.interview.common.persistence.BaseEntity;
import java.math.BigDecimal;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 面试报告实体，保存评估结果、维度摘要和复习计划 JSON，供当次报告长期重放。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("interview_report")
public class InterviewReport extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long interviewId;
    private BigDecimal overallScore;
    private String overallLevel;
    private String dimensionScoreJson;
    private String strengthsJson;
    private String weaknessesJson;
    private String reportJson;
    private String reviewPlanJson;
    private String completedTopicsJson;
}
