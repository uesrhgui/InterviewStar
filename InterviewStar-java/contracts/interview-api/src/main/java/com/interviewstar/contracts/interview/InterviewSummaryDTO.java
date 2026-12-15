package com.interviewstar.contracts.interview;

import java.time.Instant;

/**
 * 面试会话摘要，供管理与其他服务只读查询。
 *
 * @param interviewId 面试 ID
 * @param userId 用户 ID
 * @param status 面试状态
 * @param createdAt 创建时间
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record InterviewSummaryDTO(
        Long interviewId,
        Long userId,
        String status,
        Instant createdAt) {
}
