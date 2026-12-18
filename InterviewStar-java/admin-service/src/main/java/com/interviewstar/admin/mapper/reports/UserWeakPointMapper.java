package com.interviewstar.admin.mapper.reports;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.reports.UserWeakPoint;
import org.apache.ibatis.annotations.Mapper;

/**
 * 薄弱点只读 Mapper，提供总览薄弱点指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface UserWeakPointMapper extends BaseMapper<UserWeakPoint> {
}
