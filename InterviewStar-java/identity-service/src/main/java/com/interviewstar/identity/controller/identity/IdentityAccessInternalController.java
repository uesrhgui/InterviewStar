package com.interviewstar.identity.controller.identity;

import com.interviewstar.contracts.identity.InterviewQuotaReservationDTO;
import com.interviewstar.contracts.identity.InterviewQuotaReservationRequest;
import com.interviewstar.contracts.identity.MembershipRenewalRequest;
import com.interviewstar.contracts.identity.MembershipStatusDTO;
import com.interviewstar.contracts.identity.UserAccessContextDTO;
import com.interviewstar.identity.service.identity.IdentityAccessService;
import com.interviewstar.identity.service.identity.IdentityMembershipQuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Identity 内部访问上下文、会员续期与额度预占接口，按 IdentityAccessClient 契约返回裸 DTO。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequestMapping("/internal/v1/identity")
@RequiredArgsConstructor
public class IdentityAccessInternalController {

    private final IdentityAccessService identityAccessService;
    private final IdentityMembershipQuotaService identityMembershipQuotaService;

    /**
     * 查询指定用户角色、状态和当前会员权益。
     *
     * @param userId 用户 ID
     * @return 用户访问上下文
     */
    @GetMapping("/users/{userId}/access-context")
    public UserAccessContextDTO getAccessContext(@PathVariable Long userId) {
        return identityAccessService.getAccessContext(userId);
    }

    /**
     * 按幂等键为用户顺延会员有效期并返回最新会员与额度状态。
     *
     * @param userId 用户 ID
     * @param request 续期请求
     * @return 更新后的会员与额度状态
     */
    @PostMapping("/users/{userId}/membership/renewals")
    public MembershipStatusDTO renewMembership(
            @PathVariable Long userId,
            @RequestBody MembershipRenewalRequest request) {
        return identityMembershipQuotaService.renewMembership(userId, request);
    }

    /**
     * 为指定用户预占一次月度面试额度。
     *
     * @param userId 用户 ID
     * @param request 预占请求
     * @return 预占结果
     */
    @PostMapping("/users/{userId}/interview-quota/reservations")
    public InterviewQuotaReservationDTO reserveInterviewQuota(
            @PathVariable Long userId,
            @RequestBody InterviewQuotaReservationRequest request) {
        return identityMembershipQuotaService.reserveInterviewQuota(userId, request);
    }

    /**
     * 确认已完成会话创建的额度预占记录。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 确认后的预占状态
     */
    @PostMapping("/interview-quota/reservations/{reservationKey}/confirm")
    public InterviewQuotaReservationDTO confirmInterviewQuota(@PathVariable String reservationKey) {
        return identityMembershipQuotaService.confirmInterviewQuota(reservationKey);
    }

    /**
     * 释放尚未确认的额度预占记录并返还月度次数。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 释放后的预占状态
     */
    @PostMapping("/interview-quota/reservations/{reservationKey}/release")
    public InterviewQuotaReservationDTO releaseInterviewQuota(@PathVariable String reservationKey) {
        return identityMembershipQuotaService.releaseInterviewQuota(reservationKey);
    }
}
