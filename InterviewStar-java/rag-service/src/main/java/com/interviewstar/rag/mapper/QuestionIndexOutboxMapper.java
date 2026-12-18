package com.interviewstar.rag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.rag.model.entity.QuestionIndexOutbox;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题目索引 outbox Mapper，负责查询待处理事件和更新消费状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionIndexOutboxMapper extends BaseMapper<QuestionIndexOutbox> {
}
