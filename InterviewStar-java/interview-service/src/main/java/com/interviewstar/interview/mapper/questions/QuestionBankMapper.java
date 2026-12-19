package com.interviewstar.interview.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.interview.model.entity.questions.QuestionBank;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 题库 Mapper，沿用答案宇宙 MyBatis-Plus 数据访问方式。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionBankMapper extends BaseMapper<QuestionBank> {

    /**
     * 在事务内锁定未删除题库，供关系绑定和删除流程串行化使用。
     *
     * @param id 题库 ID
     * @return 已锁定题库，不存在时返回 null
     */
    @Select("SELECT * FROM question_bank WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    QuestionBank selectByIdForUpdate(@Param("id") Long id);
}
