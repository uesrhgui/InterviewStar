package com.interviewstar.content.model.entity.practice;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户题目练习状态、收藏错题与个人笔记实体，对应 user_question_practice 表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("user_question_practice")
public class UserQuestionPractice implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long questionId;

    private Integer favorited;

    private Integer mistake;

    private String mastery;

    private String noteContent;

    private LocalDateTime lastPracticedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
