package com.interviewstar.rag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.rag.model.entity.QuestionBank;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题库只读 Mapper，提供索引归属和会员题库权限查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionBankMapper extends BaseMapper<QuestionBank> {
}
