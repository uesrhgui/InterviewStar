package com.interviewstar.interview.model.entity.questions;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.interviewstar.interview.common.persistence.BaseEntity;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 题目实体，保留答案宇宙题目主体并映射结构化标签、归属、来源和内容哈希。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("question")
public class Question extends BaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private String content;

    private String answer;

    private String tagsJson;

    private String skillsJson;

    private String questionType;

    private String difficulty;

    private Boolean memberOnly;

    private String ownerType;

    private Long ownerId;

    private String contentHash;

    private String sourceType;

    private Long importTaskId;

    private Long legacyQuestionId;

    private Long createdBy;
}
