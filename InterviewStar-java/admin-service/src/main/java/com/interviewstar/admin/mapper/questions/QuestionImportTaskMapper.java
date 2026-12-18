package com.interviewstar.admin.mapper.questions;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.questions.QuestionImportTask;
import org.apache.ibatis.annotations.Mapper;

/**
 * 导入任务只读 Mapper，提供系统总览导入指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface QuestionImportTaskMapper extends BaseMapper<QuestionImportTask> {
}
