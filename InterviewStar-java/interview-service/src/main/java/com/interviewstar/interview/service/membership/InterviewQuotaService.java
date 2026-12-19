package com.interviewstar.interview.service.membership;

import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.config.PlatformProperties;
import com.interviewstar.interview.mapper.membership.InterviewQuotaUsageMapper;
import com.interviewstar.interview.mapper.users.UserMapper;
import com.interviewstar.interview.model.entity.membership.InterviewQuotaUsage;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.model.enums.users.UserRoleEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 面试月额度过渡服务，复用共享 users 与 interview_quota_usage 表的行锁消费协议。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class InterviewQuotaService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String ENABLED = "ENABLED";

    private final UserMapper userMapper;
    private final InterviewQuotaUsageMapper quotaUsageMapper;
    private final PlatformProperties properties;

    /**
     * 判断用户是否拥有有效会员权益，管理员直接放行，其他用户按会员到期时间判断。
     *
     * @param user 当前用户，可为空
     * @return 可访问会员内容时返回 true
     */
    public boolean hasMemberAccess(User user) {
        return isAdmin(user) || isActiveMember(user);
    }

    /**
     * 在当前事务内消费一次月度额度，管理员跳过，普通用户和会员按角色上限检查。
     *
     * @param userId 当前用户 ID
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void consumeInterviewQuota(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        User lockedUser = userMapper.selectByIdForUpdate(userId);
        if (lockedUser == null || !ENABLED.equals(lockedUser.getStatus())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
        if (isAdmin(lockedUser)) {
            return;
        }
        LocalDate usageMonth = LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1);
        int limit = isActiveMember(lockedUser)
                ? properties.getMembership().getMemberMonthlyInterviews()
                : properties.getMembership().getFreeMonthlyInterviews();
        InterviewQuotaUsage usage = quotaUsageMapper.selectByUserAndMonthForUpdate(userId, usageMonth);
        if (usage == null) {
            usage = new InterviewQuotaUsage();
            usage.setUserId(userId);
            usage.setUsageMonth(usageMonth);
            usage.setUsedCount(1);
            if (quotaUsageMapper.insert(usage) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度更新失败");
            }
            return;
        }
        if (usage.getUsedCount() >= limit) {
            throw new BusinessException(ErrorCode.INTERVIEW_QUOTA_EXCEEDED);
        }
        usage.setUsedCount(usage.getUsedCount() + 1);
        if (quotaUsageMapper.updateById(usage) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度更新失败");
        }
    }

    /**
     * 判断用户是否为管理员。
     *
     * @param user 当前用户，可为空
     * @return 管理员返回 true
     */
    private boolean isAdmin(User user) {
        return user != null && UserRoleEnum.ADMIN.getValue().equals(user.getUserRole());
    }

    /**
     * 判断用户会员是否仍在有效期内。
     *
     * @param user 当前用户，可为空
     * @return 有效会员返回 true
     */
    private boolean isActiveMember(User user) {
        return user != null && user.getMemberExpireAt() != null
                && user.getMemberExpireAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
    }
}
