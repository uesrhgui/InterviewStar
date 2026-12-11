package com.interviewstar.platform.interview.service;

/**
 * 面试导出服务，将当次报告和逐题快照导出为 Markdown。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface InterviewExportService {

    /**
     * 导出当前用户当次面试的 Markdown 内容。
     *
     * @param userId 当前用户 ID
     * @param interviewId 面试 ID
     * @return Markdown 文本
     */
    String exportMarkdown(Long userId, Long interviewId);
}
