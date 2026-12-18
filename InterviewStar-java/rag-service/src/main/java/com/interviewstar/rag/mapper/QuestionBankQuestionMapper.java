package com.interviewstar.rag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.rag.model.entity.QuestionBankQuestion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题库题目关系只读 Mapper。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionBankQuestionMapper extends BaseMapper<QuestionBankQuestion> {
}
