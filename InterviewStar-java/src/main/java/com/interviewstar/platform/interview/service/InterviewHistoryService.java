package com.interviewstar.platform.interview.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.interview.model.InterviewHistoryQuery;
import com.interviewstar.platform.interview.model.InterviewHistoryVO;

/**
 * 面试历史查询服务，只返回当前用户自己的记录。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface InterviewHistoryService {

    /**
     * 分页查询当前用户历史面试摘要。
     *
     * @param userId 当前用户 ID
     * @param query 筛选条件
     * @return 历史摘要分页
     */
    Page<InterviewHistoryVO> listOwned(Long userId, InterviewHistoryQuery query);
}
