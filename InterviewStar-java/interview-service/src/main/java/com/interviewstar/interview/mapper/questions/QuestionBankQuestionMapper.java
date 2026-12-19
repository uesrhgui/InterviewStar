package com.interviewstar.interview.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.interview.model.entity.questions.QuestionBankQuestion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题库题目关系 Mapper，提供多对多关系的基础持久化操作。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionBankQuestionMapper extends BaseMapper<QuestionBankQuestion> {
}
