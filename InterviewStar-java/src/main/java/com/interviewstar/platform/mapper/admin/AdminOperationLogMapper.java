package com.interviewstar.platform.mapper.admin;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.model.entity.admin.AdminOperationLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 管理员操作日志 Mapper，提供日志持久化、分页和条件统计能力。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface AdminOperationLogMapper extends BaseMapper<AdminOperationLog> {
}
