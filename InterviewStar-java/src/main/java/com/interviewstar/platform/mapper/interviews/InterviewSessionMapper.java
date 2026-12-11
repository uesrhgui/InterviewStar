package com.interviewstar.platform.mapper.interviews;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.interview.model.InterviewSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * 面试会话 Mapper，访问统一 interview_session 事实表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewSessionMapper extends BaseMapper<InterviewSession> {
}
