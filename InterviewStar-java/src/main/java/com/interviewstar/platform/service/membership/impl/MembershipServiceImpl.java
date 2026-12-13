package com.interviewstar.platform.service.membership.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;
import com.interviewstar.platform.config.PlatformProperties;
import com.interviewstar.platform.mapper.membership.InterviewQuotaUsageMapper;
import com.interviewstar.platform.mapper.membership.MembershipOrderMapper;
import com.interviewstar.platform.mapper.users.UserMapper;
import com.interviewstar.platform.model.entity.membership.InterviewQuotaUsage;
import com.interviewstar.platform.model.entity.membership.MembershipOrder;
import com.interviewstar.platform.model.entity.users.User;
import com.interviewstar.platform.model.enums.users.UserRoleEnum;
import com.interviewstar.platform.model.vo.membership.MembershipOrderVO;
import com.interviewstar.platform.model.vo.membership.MembershipStatusVO;
import com.interviewstar.platform.service.membership.MembershipService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会员服务实现，使用数据库行锁保障额度消费和模拟支付回调的并发一致性。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class MembershipServiceImpl implements MembershipService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String MOCK = "MOCK";
    private static final String PENDING = "PENDING";
    private static final String PAID = "PAID";
    private static final String ENABLED = "ENABLED";

    private final UserMapper userMapper;
    private final MembershipOrderMapper orderMapper;
    private final InterviewQuotaUsageMapper quotaUsageMapper;
    private final PlatformProperties properties;

    /**
     * 查询会员状态和当月额度；管理员返回不限次数。
     *
     * @param user 当前用户
     * @return 会员与额度状态
     */
    @Override
    public MembershipStatusVO getStatus(User user) {
        requireValidUser(user);
        LocalDate usageMonth = LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1);
        int used = currentUsage(user.getId(), usageMonth);
        boolean active = isActiveMember(user);
        boolean unlimited = isAdmin(user);
        int limit = unlimited ? -1 : active
                ? properties.getMembership().getMemberMonthlyInterviews()
                : properties.getMembership().getFreeMonthlyInterviews();
        MembershipStatusVO view = new MembershipStatusVO();
        view.setMemberActive(active);
        view.setMemberExpireAt(user.getMemberExpireAt());
        view.setUsageMonth(usageMonth);
        view.setMonthlyInterviewUsed(used);
        view.setMonthlyInterviewLimit(limit);
        view.setMonthlyInterviewRemaining(unlimited ? -1 : Math.max(limit - used, 0));
        view.setMemberMonthlyInterviews(properties.getMembership().getMemberMonthlyInterviews());
        view.setUnlimited(unlimited);
        view.setPlanCode(properties.getMembership().getPlanCode());
        view.setPlanName(properties.getMembership().getPlanName());
        view.setPriceFen(properties.getMembership().getPriceFen());
        view.setDurationDays(properties.getMembership().getDurationDays());
        view.setMockPaymentEnabled(properties.getMembership().isMockPaymentEnabled());
        return view;
    }

    /**
     * 创建待支付订单，金额、时长和套餐名称全部来自服务端配置。
     *
     * @param user 当前用户
     * @param planCode 套餐编码
     * @return 订单视图
     */
    @Override
    public MembershipOrderVO createOrder(User user, String planCode) {
        requireValidUser(user);
        if (isAdmin(user)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "管理员无需开通会员");
        }
        PlatformProperties.Membership membership = properties.getMembership();
        if (!Objects.equals(membership.getPlanCode(), planCode)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "会员套餐不存在");
        }
        MembershipOrder order = new MembershipOrder();
        order.setOrderNo("MS" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase());
        order.setUserId(user.getId());
        order.setPlanCode(membership.getPlanCode());
        order.setPlanName(membership.getPlanName());
        order.setAmountFen(membership.getPriceFen());
        order.setDurationDays(membership.getDurationDays());
        order.setChannel(MOCK);
        order.setStatus(PENDING);
        if (orderMapper.insert(order) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员订单创建失败");
        }
        return toOrderView(order);
    }

    /**
     * 模拟支付成功回调，锁定用户和订单后在当前有效期基础上顺延会员。
     *
     * @param user 当前用户
     * @param orderNo 平台订单号
     * @return 更新后的会员状态
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MembershipStatusVO mockPay(User user, String orderNo) {
        requireValidUser(user);
        if (!properties.getMembership().isMockPaymentEnabled()) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "模拟支付当前未启用");
        }
        User lockedUser = userMapper.selectByIdForUpdate(user.getId());
        if (lockedUser == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        MembershipOrder order = orderMapper.selectByOrderNoForUpdate(orderNo);
        if (order == null || !Objects.equals(order.getUserId(), user.getId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "会员订单不存在");
        }
        if (PAID.equals(order.getStatus())) {
            return getStatus(lockedUser);
        }
        if (!PENDING.equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员订单状态不允许支付");
        }
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        LocalDateTime start = lockedUser.getMemberExpireAt() != null
                && lockedUser.getMemberExpireAt().isAfter(now)
                ? lockedUser.getMemberExpireAt()
                : now;
        LocalDateTime expireAt = start.plusDays(order.getDurationDays());
        lockedUser.setMemberExpireAt(expireAt);
        if (userMapper.updateById(lockedUser) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员有效期更新失败");
        }
        order.setStatus(PAID);
        order.setChannel(MOCK);
        order.setProviderTradeNo("MOCK-" + orderNo);
        order.setPaidAt(now);
        if (orderMapper.updateById(order) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员订单更新失败");
        }
        return getStatus(lockedUser);
    }

    /**
     * 判断会员权益，管理员直接放行，其他用户按到期时间判断。
     *
     * @param user 当前用户，可为空
     * @return 可访问会员内容时返回 true
     */
    @Override
    public boolean hasMemberAccess(User user) {
        return isAdmin(user) || isActiveMember(user);
    }

    /**
     * 在当前事务内消费一次月度额度，管理员跳过，普通用户和会员按角色上限检查。
     *
     * @param userId 当前用户 ID
     */
    @Override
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
     * 查询当月已消费次数，不存在额度记录时返回 0。
     *
     * @param userId 用户 ID
     * @param usageMonth 自然月首日
     * @return 已消费次数
     */
    private int currentUsage(Long userId, LocalDate usageMonth) {
        InterviewQuotaUsage usage = quotaUsageMapper.selectOne(new QueryWrapper<InterviewQuotaUsage>()
                .eq("user_id", userId)
                .eq("usage_month", usageMonth));
        return usage == null ? 0 : usage.getUsedCount();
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
     * 校验服务调用方传入的用户有效。
     *
     * @param user 当前用户
     */
    private void requireValidUser(User user) {
        if (user == null || user.getId() == null || !ENABLED.equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
    }

    /**
     * 将订单实体转换为前端可展示的订单视图。
     *
     * @param order 会员订单
     * @return 订单视图
     */
    private MembershipOrderVO toOrderView(MembershipOrder order) {
        MembershipOrderVO view = new MembershipOrderVO();
        view.setOrderNo(order.getOrderNo());
        view.setPlanCode(order.getPlanCode());
        view.setPlanName(order.getPlanName());
        view.setAmountFen(order.getAmountFen());
        view.setDurationDays(order.getDurationDays());
        view.setChannel(order.getChannel());
        view.setStatus(order.getStatus());
        view.setCreatedAt(order.getCreatedAt());
        return view;
    }
}
