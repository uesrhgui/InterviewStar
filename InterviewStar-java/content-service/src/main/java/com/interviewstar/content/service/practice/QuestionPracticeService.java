package com.interviewstar.content.service.practice;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.content.model.dto.practice.QuestionPracticeUpdateRequest;
import com.interviewstar.content.model.entity.users.User;
import com.interviewstar.content.model.vo.practice.PracticeCollectionItemVO;
import com.interviewstar.content.model.vo.practice.PracticeSummaryVO;
import com.interviewstar.content.model.vo.practice.QuestionPracticeDetailVO;
import com.interviewstar.content.model.vo.practice.QuestionPracticeStateVO;
import java.util.List;

/**
 * 用户刷题状态、收藏夹、错题本与个人笔记服务接口。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface QuestionPracticeService {

    /**
     * 查询当前登录用户的全局刷题汇总统计。
     *
     * @param loginUser 当前登录用户
     * @return 全局刷题统计视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    PracticeSummaryVO getSummary(User loginUser);

    /**
     * 批量查询当前登录用户在指定题目集合上的状态摘要。
     *
     * @param loginUser 当前登录用户
     * @param questionIds 题目 ID 列表（最多 200 项）
     * @return 已存在练习记录的状态列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    List<QuestionPracticeStateVO> queryStates(User loginUser, List<Long> questionIds);

    /**
     * 查询当前登录用户在单道可见题目上的练习状态与笔记全文。
     *
     * @param loginUser 当前登录用户
     * @param questionId 题目 ID
     * @return 单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    QuestionPracticeDetailVO getQuestionPractice(User loginUser, Long questionId);

    /**
     * 幂等更新当前登录用户在单道可见题目上的收藏、错题、掌握度与个人笔记。
     *
     * @param loginUser 当前登录用户
     * @param questionId 题目 ID
     * @param request 部分更新请求
     * @return 更新后的单题练习详情视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    QuestionPracticeDetailVO updateQuestionPractice(
            User loginUser, Long questionId, QuestionPracticeUpdateRequest request);

    /**
     * 分页查询当前登录用户的收藏夹或错题本条目。
     *
     * @param loginUser 当前登录用户
     * @param type 集合类型（FAVORITE 或 MISTAKE）
     * @param keyword 可选题目标题搜索词
     * @param page 页码（>= 1）
     * @param size 每页大小（1..50）
     * @return 收藏或错题分页结果
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    Page<PracticeCollectionItemVO> listCollections(
            User loginUser, String type, String keyword, int page, int size);
}
