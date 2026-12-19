package com.interviewstar.interview.model.entity.questions;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 题库题目关系实体，保留旧多对多关系模型并适配当前唯一键与外键表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("question_bank_question")
public class QuestionBankQuestion implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long questionBankId;

    private Long questionId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
