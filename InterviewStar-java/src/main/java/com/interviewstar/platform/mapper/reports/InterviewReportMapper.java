package com.interviewstar.platform.mapper.reports;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.interview.model.InterviewReport;
import org.apache.ibatis.annotations.Mapper;

/**
 * 面试报告 Mapper，访问 interview_report 事实表并支持逻辑删除。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewReportMapper extends BaseMapper<InterviewReport> {
}
