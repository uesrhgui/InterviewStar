package com.interviewstar.platform.interview.service;

import com.interviewstar.platform.interview.model.InterviewCreateRequest;
import com.interviewstar.platform.interview.model.InterviewQuestionVO;
import com.interviewstar.platform.interview.model.InterviewSessionVO;
import java.util.List;

/**
 * 当次面试会话服务，负责创建、所有权查询和题目快照查询，不提供历史列表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface InterviewService {

    /**
     * 解析输入、校验题库可见范围与每日配额后创建面试。
     *
     * @param userId 当前用户 ID
     * @param request 创建请求
     * @return 新面试 ID
     */
    Long create(Long userId, InterviewCreateRequest request);

    /**
     * 查询当前用户拥有的当次会话，他人资源统一返回 404。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     * @return 会话视图
     */
    InterviewSessionVO getOwned(Long userId, Long interviewId);

    /**
     * 查询当前用户当次面试的题目快照与问答。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     * @return 题目视图列表
     */
    List<InterviewQuestionVO> listOwnedQuestions(Long userId, Long interviewId);

    /**
     * 当前用户主动删除面试，清除原文和题目回答，并逻辑删除会话与报告。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     */
    void deleteOwned(Long userId, Long interviewId);
}
