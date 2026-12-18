package com.interviewstar.admin.mapper.reports;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.reports.InterviewReport;
import org.apache.ibatis.annotations.Mapper;

/**
 * 面试报告只读 Mapper，提供总览报告指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewReportMapper extends BaseMapper<InterviewReport> {
}
