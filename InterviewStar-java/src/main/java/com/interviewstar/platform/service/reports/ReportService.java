package com.interviewstar.platform.service.reports;

import com.interviewstar.platform.interview.model.InterviewReportVO;

/**
 * 当次面试报告查询服务，只读取已持久化快照报告，不重新加载当前题库答案。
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
}
