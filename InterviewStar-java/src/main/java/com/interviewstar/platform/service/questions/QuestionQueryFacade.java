package com.interviewstar.platform.service.questions;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.platform.model.dto.questions.QuestionDTO;
import com.interviewstar.platform.model.dto.questions.QuestionQuery;
import java.util.Collection;
import java.util.List;

/**
 * AI 题目只读查询门面，仅暴露当前用户可检索题目的查询方法，不提供任何写操作。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface QuestionQueryFacade {

    /**
     * 分页检索官方公开题库和当前用户个人题库中的题目。
     *
     * @param userId 当前用户 ID
     * @param query 查询条件
     * @return 可访问题目分页
     */
    Page<QuestionDTO> searchAccessible(Long userId, QuestionQuery query);

    /**
     * 按 ID 集合获取当前用户可访问题目，静默过滤无权访问的 ID。
     *
     * @param userId 当前用户 ID
     * @param ids 题目 ID 集合
     * @return 可访问题目列表
     */
    List<QuestionDTO> findAccessible(Long userId, Collection<Long> ids);
}
