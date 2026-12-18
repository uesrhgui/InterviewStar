package com.interviewstar.admin.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.questions.Question;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题目只读 Mapper，提供系统总览题目指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionMapper extends BaseMapper<Question> {
}
