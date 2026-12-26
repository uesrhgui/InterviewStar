package com.interviewstar.contracts.identity;

import com.interviewstar.contracts.common.InterviewStarFeignConfiguration;
import com.interviewstar.contracts.common.InternalServiceNames;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Identity 服务内部用户访问上下文、会员续期与面试额度契约。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@FeignClient(
        name = InternalServiceNames.IDENTITY,
        configuration = InterviewStarFeignConfiguration.class)
public interface IdentityAccessClient {

    /**
     * 查询用户角色、状态和当前会员权益。
     *
     * @param userId 用户 ID
     * @return 用户访问上下文
     */
    @GetMapping("/internal/v1/identity/users/{userId}/access-context")
    UserAccessContextDTO getAccessContext(@PathVariable("userId") Long userId);

    /**
     * 按幂等键为用户顺延会员有效期，并返回最新会员与当月额度状态。
     *
     * @param userId 用户 ID
     * @param request 会员续期请求
     * @return 更新后的会员与额度状态
     */
    @PostMapping("/internal/v1/identity/users/{userId}/membership/renewals")
    MembershipStatusDTO renewMembership(
            @PathVariable("userId") Long userId,
            @RequestBody MembershipRenewalRequest request);

    /**
     * 在创建面试前预占一次月度面试额度；管理员返回 BYPASSED 且不计数。
     *
     * @param userId 用户 ID
     * @param request 额度预占请求
     * @return 额度预占结果
     */
    @PostMapping("/internal/v1/identity/users/{userId}/interview-quota/reservations")
    InterviewQuotaReservationDTO reserveInterviewQuota(
            @PathVariable("userId") Long userId,
            @RequestBody InterviewQuotaReservationRequest request);

    /**
     * 确认已完成会话创建的额度预占记录。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 更新后的额度预占结果
     */
    @PostMapping("/internal/v1/identity/interview-quota/reservations/{reservationKey}/confirm")
    InterviewQuotaReservationDTO confirmInterviewQuota(
            @PathVariable("reservationKey") String reservationKey);

    /**
     * 释放尚未确认的额度预占记录并返还月度次数。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 更新后的额度预占结果
     */
    @PostMapping("/internal/v1/identity/interview-quota/reservations/{reservationKey}/release")
    InterviewQuotaReservationDTO releaseInterviewQuota(
            @PathVariable("reservationKey") String reservationKey);
}
