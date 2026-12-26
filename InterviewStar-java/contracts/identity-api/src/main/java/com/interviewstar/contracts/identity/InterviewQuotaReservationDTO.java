package com.interviewstar.contracts.identity;

import java.time.LocalDate;

/**
 * 面试月度额度预占结果快照。
 *
 * @param reservationKey 预占唯一幂等键
 * @param userId 用户 ID
 * @param status 预占状态（RESERVED、CONFIRMED、RELEASED、BYPASSED）
 * @param usageMonth 额度所属自然月首日
 * @param usedCount 当月已消费次数
 * @param limit 当月上限，管理员为 -1
 * @param remaining 当月剩余次数，管理员为 -1
 * @param unlimited 是否不限次数
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record InterviewQuotaReservationDTO(
        String reservationKey,
        Long userId,
        String status,
        LocalDate usageMonth,
        int usedCount,
        int limit,
        int remaining,
        boolean unlimited) {
}
