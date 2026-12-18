package com.interviewstar.admin.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.questions.QuestionBank;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题库只读 Mapper，提供系统总览题库指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionBankMapper extends BaseMapper<QuestionBank> {
}
