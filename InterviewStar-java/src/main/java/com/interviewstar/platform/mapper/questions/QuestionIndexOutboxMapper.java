package com.interviewstar.platform.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.model.entity.questions.QuestionIndexOutbox;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题目索引 outbox Mapper，持久化与题库事务同时提交的索引事件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionIndexOutboxMapper extends BaseMapper<QuestionIndexOutbox> {
}
