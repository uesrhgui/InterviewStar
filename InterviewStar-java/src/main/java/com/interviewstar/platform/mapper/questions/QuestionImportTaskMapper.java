package com.interviewstar.platform.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.model.entity.questions.QuestionImportTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 题库导入任务 Mapper，提供任务持久化与包含逻辑删除记录的幂等查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionImportTaskMapper extends BaseMapper<QuestionImportTask> {

    /**
     * 按用户和幂等键查询任务，不过滤逻辑删除记录，以正确处理数据库唯一键占用。
     *
     * @param userId 用户 ID
     * @param idempotencyKey 幂等键
     * @return 已存在任务，不存在时返回 null
     */
    @Select("SELECT * FROM question_import_task WHERE user_id = #{userId} "
            + "AND idempotency_key = #{idempotencyKey} LIMIT 1")
    QuestionImportTask selectByUserAndIdempotencyIncludingDeleted(@Param("userId") Long userId,
            @Param("idempotencyKey") String idempotencyKey);
}
