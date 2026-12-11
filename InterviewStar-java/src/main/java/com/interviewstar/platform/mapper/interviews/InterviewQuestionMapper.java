package com.interviewstar.platform.mapper.interviews;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.platform.interview.model.InterviewQuestion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 面试题目快照 Mapper，访问 interview_question 表并保存问答事实。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface InterviewQuestionMapper extends BaseMapper<InterviewQuestion> {
}
