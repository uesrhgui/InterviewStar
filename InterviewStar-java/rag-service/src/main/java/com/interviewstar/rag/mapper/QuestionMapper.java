package com.interviewstar.rag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.rag.model.entity.Question;
import org.apache.ibatis.annotations.Mapper;

/**
 * 题目只读 Mapper，提供索引文档构造和权限复核所需的题目查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionMapper extends BaseMapper<Question> {
}
