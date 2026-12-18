package com.interviewstar.rag.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 题库与题目关系只读实体。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
@TableName("question_bank_question")
public class QuestionBankQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long questionBankId;
    private Long questionId;
}
