package com.interviewstar.identity.service.membership.impl;

import com.interviewstar.identity.common.exception.BusinessException;
import com.interviewstar.identity.common.exception.ErrorCode;
import com.interviewstar.identity.config.PlatformProperties;
import com.interviewstar.identity.mapper.membership.InterviewQuotaUsageMapper;
import com.interviewstar.identity.model.entity.membership.InterviewQuotaUsage;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.enums.users.UserRoleEnum;
import com.interviewstar.identity.model.vo.membership.MembershipStatusVO;
import com.interviewstar.identity.service.membership.MembershipStatusService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 会员状态查询实现，按 Asia/Shanghai 自然月读取 users 与 interview_quota_usage。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class MembershipStatusServiceImpl implements MembershipStatusService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String ENABLED = "ENABLED";

    private final InterviewQuotaUsageMapper quotaUsageMapper;
    private final PlatformProperties properties;

    /**
     * 查询会员状态和当月额度；管理员返回不限次数。
     *
     * @param user 当前登录用户
     * @return 会员与额度状态
     */
    @Override
    public MembershipStatusVO getStatus(User user) {
        requireValidUser(user);
        LocalDate usageMonth = LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1);
        int used = currentUsage(user.getId(), usageMonth);
        boolean active = isActiveMember(user);
        boolean unlimited = isAdmin(user);
        PlatformProperties.Membership membership = properties.getMembership();
        int limit = unlimited ? -1 : active
                ? membership.getMemberMonthlyInterviews()
                : membership.getFreeMonthlyInterviews();
        MembershipStatusVO view = new MembershipStatusVO();
        view.setMemberActive(active);
        view.setMemberExpireAt(user.getMemberExpireAt());
        view.setUsageMonth(usageMonth);
        view.setMonthlyInterviewUsed(used);
        view.setMonthlyInterviewLimit(limit);
        view.setMonthlyInterviewRemaining(unlimited ? -1 : Math.max(limit - used, 0));
        view.setMemberMonthlyInterviews(membership.getMemberMonthlyInterviews());
        view.setUnlimited(unlimited);
        view.setPlanCode(membership.getPlanCode());
        view.setPlanName(membership.getPlanName());
        view.setPriceFen(membership.getPriceFen());
        view.setDurationDays(membership.getDurationDays());
        view.setMockPaymentEnabled(membership.isMockPaymentEnabled());
        return view;
    }

    /**
     * 查询当月已消费次数，不存在额度记录时返回 0。
     *
     * @param userId 用户 ID
     * @param usageMonth 自然月首日
     * @return 已消费次数
     */
    private int currentUsage(Long userId, LocalDate usageMonth) {
        InterviewQuotaUsage usage = quotaUsageMapper.selectByUserAndMonth(userId, usageMonth);
        return usage == null ? 0 : usage.getUsedCount();
    }

    /**
     * 判断用户会员是否仍在有效期内。
     *
     * @param user 当前用户
     * @return 有效会员返回 true
     */
    private boolean isActiveMember(User user) {
        return user != null && user.getMemberExpireAt() != null
                && user.getMemberExpireAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
    }

    /**
     * 判断用户是否为管理员。
     *
     * @param user 当前用户
     * @return 管理员返回 true
     */
    private boolean isAdmin(User user) {
        return user != null && UserRoleEnum.ADMIN.getValue().equals(user.getUserRole());
    }

    /**
     * 校验当前用户存在且处于启用状态。
     *
     * @param user 当前用户
     */
    private void requireValidUser(User user) {
        if (user == null || user.getId() == null || !ENABLED.equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
    }
}
