package com.interviewstar.admin.mapper.interviews;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.admin.model.entity.interviews.InterviewSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 面试会话只读 Mapper，提供总览会话指标统计。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewSessionMapper extends BaseMapper<InterviewSession> {
}
