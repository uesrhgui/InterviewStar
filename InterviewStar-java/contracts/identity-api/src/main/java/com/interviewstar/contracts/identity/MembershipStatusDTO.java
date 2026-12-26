package com.interviewstar.contracts.identity;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 会员权益与月度面试额度快照，供内部服务在续期后直接返回最新状态。
 *
 * @param userId 用户 ID
 * @param memberActive 当前是否有效会员
 * @param memberExpireAt 会员到期时间
 * @param usageMonth 额度所属自然月首日
 * @param monthlyInterviewUsed 当月已消费面试次数
 * @param monthlyInterviewLimit 当月面试次数上限，不限次数时为 -1
 * @param monthlyInterviewRemaining 当月剩余面试次数，不限次数时为 -1
 * @param memberMonthlyInterviews 有效会员每月面试次数上限
 * @param unlimited 是否不限次数
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public record MembershipStatusDTO(
        Long userId,
        boolean memberActive,
        Instant memberExpireAt,
        LocalDate usageMonth,
        int monthlyInterviewUsed,
        int monthlyInterviewLimit,
        int monthlyInterviewRemaining,
        int memberMonthlyInterviews,
        boolean unlimited) {
}
