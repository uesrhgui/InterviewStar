package com.interviewstar.interview.service.reports;

import com.interviewstar.interview.model.InterviewReportVO;
import java.util.List;

/**
 * 当次面试报告查询与复习打卡服务，只读取已持久化快照报告，不重新加载当前题库答案。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface ReportService {

    /**
     * 获取当前用户拥有的当次报告。
     *
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @return 报告视图
     */
    InterviewReportVO getOwnedReport(Long userId, Long interviewId);

    /**
     * 更新当前用户拥有的当次评估报告复习计划完成进度。
     *
     * @param userId 用户 ID
     * @param interviewId 面试 ID
     * @param completedTopics 已勾选完成的复习计划主题键列表
     * @return 去重归一化后的已完成主题键列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    List<String> updateReviewProgress(Long userId, Long interviewId, List<String> completedTopics);
}
