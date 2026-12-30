package com.interviewstar.billing.service.membership.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.billing.common.exception.BusinessException;
import com.interviewstar.billing.common.exception.ErrorCode;
import com.interviewstar.billing.config.PlatformProperties;
import com.interviewstar.billing.mapper.membership.MembershipOrderMapper;
import com.interviewstar.billing.model.entity.membership.MembershipOrder;
import com.interviewstar.billing.model.entity.users.User;
import com.interviewstar.billing.model.enums.users.UserRoleEnum;
import com.interviewstar.billing.model.vo.membership.MembershipOrderVO;
import com.interviewstar.billing.model.vo.membership.MembershipStatusVO;
import com.interviewstar.billing.service.membership.MembershipService;
import com.interviewstar.contracts.billing.BillingOrderDTO;
import com.interviewstar.contracts.common.RemoteServiceException;
import com.interviewstar.contracts.identity.IdentityAccessClient;
import com.interviewstar.contracts.identity.MembershipRenewalRequest;
import com.interviewstar.contracts.identity.MembershipStatusDTO;
import feign.FeignException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会员订单服务实现，通过 Identity 内部契约完成幂等会员续期，不再直接写入 users 或读取额度表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MembershipServiceImpl implements MembershipService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String MOCK = "MOCK";
    private static final String PENDING = "PENDING";
    private static final String PAID = "PAID";
    private static final String ENABLED = "ENABLED";
    private static final int MAX_PAGE_SIZE = 50;
    private static final Set<String> ALLOWED_ORDER_STATUSES =
            Set.of(PENDING, PAID, "CLOSED", "REFUNDED");

    private final MembershipOrderMapper orderMapper;
    private final IdentityAccessClient identityAccessClient;
    private final PlatformProperties properties;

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
     * 分页查询当前登录用户本人的会员订单历史，严格按 user_id 隔离并支持状态筛选。
     *
     * @param user 当前登录用户
     * @param page 页码，从 1 开始
     * @param size 每页条数，1 到 50
     * @param status 可选状态筛选
     * @return 会员订单视图分页
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Override
    public Page<MembershipOrderVO> listOrders(User user, int page, int size, String status) {
        requireValidUser(user);
        if (page < 1) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "页码必须大于等于 1");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "每页条数需在 1 到 50 之间");
        }
        QueryWrapper<MembershipOrder> wrapper = new QueryWrapper<MembershipOrder>()
                .eq("user_id", user.getId())
                .orderByDesc("created_at", "id");
        if (status != null && !status.isBlank()) {
            String normalizedStatus = status.trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_ORDER_STATUSES.contains(normalizedStatus)) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的订单状态筛选");
            }
            wrapper.eq("status", normalizedStatus);
        }
        Page<MembershipOrder> orderPage = orderMapper.selectPage(new Page<>(page, size), wrapper);
        Page<MembershipOrderVO> result = new Page<>(
                orderPage.getCurrent(), orderPage.getSize(), orderPage.getTotal());
        result.setRecords(orderPage.getRecords().stream().map(this::toOrderView).toList());
        return result;
    }

    /**
     * 模拟支付成功回调，锁定订单后调用 Identity 服务按订单号幂等顺延会员有效期。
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
        MembershipOrder order = orderMapper.selectByOrderNoForUpdate(orderNo);
        if (order == null || !Objects.equals(order.getUserId(), user.getId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "会员订单不存在");
        }
        if (!PENDING.equals(order.getStatus()) && !PAID.equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员订单状态不允许支付");
        }
        MembershipStatusDTO status = renewViaIdentity(order);
        if (PENDING.equals(order.getStatus())) {
            order.setStatus(PAID);
            order.setChannel(MOCK);
            order.setProviderTradeNo("MOCK-" + orderNo);
            order.setPaidAt(LocalDateTime.now(BUSINESS_ZONE));
            if (orderMapper.updateById(order) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员订单更新失败");
            }
        }
        return toStatusView(status);
    }

    /**
     * 查询会员订单并转换为内部契约 DTO，不存在或已删除时返回统一 404。
     *
     * @param orderNo 平台订单号
     * @return 订单只读状态
     */
    @Override
    public BillingOrderDTO getOrder(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "会员订单不存在");
        }
        MembershipOrder order = orderMapper.selectOne(new QueryWrapper<MembershipOrder>()
                .eq("order_no", orderNo));
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "会员订单不存在");
        }
        return new BillingOrderDTO(
                order.getOrderNo(),
                order.getUserId(),
                order.getStatus(),
                order.getAmountFen() == null ? 0 : order.getAmountFen(),
                order.getPaidAt() == null
                        ? null
                        : order.getPaidAt().atZone(BUSINESS_ZONE).toInstant());
    }

    /**
     * 调用 Identity 内部续期接口，将远端业务异常或通信异常转换为统一的平台异常。
     *
     * @param order 已锁定的会员订单
     * @return Identity 返回的最新会员与额度状态
     */
    private MembershipStatusDTO renewViaIdentity(MembershipOrder order) {
        try {
            MembershipStatusDTO status = identityAccessClient.renewMembership(
                    order.getUserId(),
                    new MembershipRenewalRequest(order.getOrderNo(), order.getDurationDays(), MOCK));
            if (status == null) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员续期响应为空");
            }
            return status;
        } catch (RemoteServiceException exception) {
            int code = exception.getCode();
            if (code == ErrorCode.PARAMS_ERROR.getCode()
                    || code == ErrorCode.NOT_LOGIN_ERROR.getCode()
                    || code == ErrorCode.NOT_FOUND_ERROR.getCode()
                    || code == ErrorCode.IDEMPOTENCY_CONFLICT.getCode()) {
                throw new BusinessException(code, exception.getMessage());
            }
            log.warn("Identity renewal rejected orderNo={} code={} traceId={}",
                    order.getOrderNo(), code, exception.getTraceId());
            throw new BusinessException(ErrorCode.OPERATION_ERROR, exception.getMessage());
        } catch (FeignException exception) {
            log.error("Identity renewal failed orderNo={} status={}", order.getOrderNo(), exception.status());
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员续期服务暂不可用，请稍后重试");
        }
    }

    /**
     * 将 Identity 返回的会员状态快照与本地套餐配置组装为前端视图。
     *
     * @param status Identity 返回的会员状态快照
     * @return 会员与额度视图
     */
    private MembershipStatusVO toStatusView(MembershipStatusDTO status) {
        PlatformProperties.Membership membership = properties.getMembership();
        MembershipStatusVO view = new MembershipStatusVO();
        view.setMemberActive(status.memberActive());
        view.setMemberExpireAt(status.memberExpireAt() == null
                ? null
                : LocalDateTime.ofInstant(status.memberExpireAt(), BUSINESS_ZONE));
        view.setUsageMonth(status.usageMonth());
        view.setMonthlyInterviewUsed(status.monthlyInterviewUsed());
        view.setMonthlyInterviewLimit(status.monthlyInterviewLimit());
        view.setMonthlyInterviewRemaining(status.monthlyInterviewRemaining());
        view.setMemberMonthlyInterviews(status.memberMonthlyInterviews());
        view.setUnlimited(status.unlimited());
        view.setPlanCode(membership.getPlanCode());
        view.setPlanName(membership.getPlanName());
        view.setPriceFen(membership.getPriceFen());
        view.setDurationDays(membership.getDurationDays());
        view.setMockPaymentEnabled(membership.isMockPaymentEnabled());
        return view;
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
     * @author juntroy
     * 了解我：www.junnote.cn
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
        view.setPaidAt(order.getPaidAt());
        return view;
    }
}
