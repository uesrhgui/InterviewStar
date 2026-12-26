package com.interviewstar.identity.service.identity;

import com.interviewstar.contracts.identity.InterviewQuotaReservationDTO;
import com.interviewstar.contracts.identity.InterviewQuotaReservationRequest;
import com.interviewstar.contracts.identity.MembershipRenewalRequest;
import com.interviewstar.contracts.identity.MembershipStatusDTO;
import com.interviewstar.identity.common.exception.BusinessException;
import com.interviewstar.identity.common.exception.ErrorCode;
import com.interviewstar.identity.config.PlatformProperties;
import com.interviewstar.identity.mapper.membership.InterviewQuotaReservationMapper;
import com.interviewstar.identity.mapper.membership.InterviewQuotaUsageMapper;
import com.interviewstar.identity.mapper.membership.MembershipRenewalLogMapper;
import com.interviewstar.identity.mapper.users.UserMapper;
import com.interviewstar.identity.model.entity.membership.InterviewQuotaReservation;
import com.interviewstar.identity.model.entity.membership.InterviewQuotaUsage;
import com.interviewstar.identity.model.entity.membership.MembershipRenewalLog;
import com.interviewstar.identity.model.entity.users.User;
import com.interviewstar.identity.model.enums.users.UserRoleEnum;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Identity 内部会员续期与面试月度额度服务，统一负责幂等日志、额度预占、确认和释放。
 *
 * <p>为避免死锁，所有写事务均严格遵循加锁顺序：
 * {@code users} → {@code membership_renewal_log} / {@code interview_quota_reservation} → {@code interview_quota_usage}。</p>
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class IdentityMembershipQuotaService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String ENABLED = "ENABLED";
    private static final String STATUS_RESERVED = "RESERVED";
    private static final String STATUS_CONFIRMED = "CONFIRMED";
    private static final String STATUS_RELEASED = "RELEASED";
    private static final String STATUS_BYPASSED = "BYPASSED";
    private static final int MAX_KEY_LENGTH = 128;
    private static final int MAX_SOURCE_LENGTH = 32;

    private final UserMapper userMapper;
    private final InterviewQuotaUsageMapper quotaUsageMapper;
    private final MembershipRenewalLogMapper renewalLogMapper;
    private final InterviewQuotaReservationMapper reservationMapper;
    private final PlatformProperties properties;

    /**
     * 按幂等键为用户顺延会员有效期；相同幂等键且参数一致时直接返回当前会员状态。
     *
     * @param userId 用户 ID
     * @param request 续期请求
     * @return 更新后的会员与额度状态
     */
    @Transactional(rollbackFor = Exception.class)
    public MembershipStatusDTO renewMembership(Long userId, MembershipRenewalRequest request) {
        if (userId == null || userId <= 0 || request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        String idempotencyKey = request.idempotencyKey();
        String source = request.source();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > MAX_KEY_LENGTH
                || source == null || source.isBlank() || source.length() > MAX_SOURCE_LENGTH
                || request.durationDays() <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "会员续期参数非法");
        }

        User lockedUser = userMapper.selectByIdForUpdate(userId);
        if (lockedUser == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        if (!ENABLED.equals(lockedUser.getStatus())
                || UserRoleEnum.BAN.getValue().equals(lockedUser.getUserRole())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }
        if (isAdmin(lockedUser)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "管理员无需开通会员");
        }

        MembershipRenewalLog existing = renewalLogMapper.selectByIdempotencyKeyForUpdate(idempotencyKey);
        if (existing != null) {
            if (!Objects.equals(existing.getUserId(), userId)
                    || !Objects.equals(existing.getDurationDays(), request.durationDays())) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT);
            }
            return toMembershipStatusDTO(lockedUser);
        }

        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE).truncatedTo(ChronoUnit.MILLIS);
        LocalDateTime previousExpireAt = lockedUser.getMemberExpireAt();
        LocalDateTime start = previousExpireAt != null && previousExpireAt.isAfter(now)
                ? previousExpireAt
                : now;
        LocalDateTime newExpireAt = start.plusDays(request.durationDays());

        MembershipRenewalLog log = new MembershipRenewalLog();
        log.setIdempotencyKey(idempotencyKey);
        log.setUserId(userId);
        log.setSource(source);
        log.setDurationDays(request.durationDays());
        log.setPreviousExpireAt(previousExpireAt);
        log.setNewExpireAt(newExpireAt);
        try {
            if (renewalLogMapper.insert(log) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员续期记录写入失败");
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT);
        }

        lockedUser.setMemberExpireAt(newExpireAt);
        if (userMapper.updateById(lockedUser) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "会员有效期更新失败");
        }
        return toMembershipStatusDTO(lockedUser);
    }

    /**
     * 在创建面试前预占一次月度额度；管理员写入不计数的旁路记录并直接放行。
     *
     * @param userId 用户 ID
     * @param request 预占请求
     * @return 预占结果
     */
    @Transactional(rollbackFor = Exception.class)
    public InterviewQuotaReservationDTO reserveInterviewQuota(
            Long userId, InterviewQuotaReservationRequest request) {
        if (userId == null || userId <= 0 || request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        String reservationKey = request.reservationKey();
        if (reservationKey == null || reservationKey.isBlank() || reservationKey.length() > MAX_KEY_LENGTH) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "额度预占键非法");
        }

        User lockedUser = userMapper.selectByIdForUpdate(userId);
        if (lockedUser == null || !ENABLED.equals(lockedUser.getStatus())
                || UserRoleEnum.BAN.getValue().equals(lockedUser.getUserRole())) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR, "登录状态无效或已过期");
        }

        InterviewQuotaReservation existing = reservationMapper.selectByReservationKeyForUpdate(reservationKey);
        if (existing != null) {
            if (!Objects.equals(existing.getUserId(), userId) || STATUS_RELEASED.equals(existing.getStatus())) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT);
            }
            return toReservationDTO(lockedUser, existing);
        }

        LocalDate usageMonth = currentUsageMonth();
        if (isAdmin(lockedUser)) {
            InterviewQuotaReservation bypassed = new InterviewQuotaReservation();
            bypassed.setReservationKey(reservationKey);
            bypassed.setUserId(userId);
            bypassed.setUsageMonth(usageMonth);
            bypassed.setStatus(STATUS_BYPASSED);
            bypassed.setCounted(Boolean.FALSE);
            insertReservation(bypassed);
            return toReservationDTO(lockedUser, bypassed);
        }

        int limit = monthlyLimit(lockedUser);
        InterviewQuotaUsage usage = quotaUsageMapper.selectByUserAndMonthForUpdate(userId, usageMonth);
        int nextUsed;
        if (usage == null) {
            if (limit <= 0) {
                throw new BusinessException(ErrorCode.INTERVIEW_QUOTA_EXCEEDED);
            }
            usage = new InterviewQuotaUsage();
            usage.setUserId(userId);
            usage.setUsageMonth(usageMonth);
            usage.setUsedCount(1);
            if (quotaUsageMapper.insert(usage) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度更新失败");
            }
            nextUsed = 1;
        } else {
            int currentUsed = usage.getUsedCount() == null ? 0 : usage.getUsedCount();
            if (currentUsed >= limit) {
                throw new BusinessException(ErrorCode.INTERVIEW_QUOTA_EXCEEDED);
            }
            nextUsed = currentUsed + 1;
            usage.setUsedCount(nextUsed);
            if (quotaUsageMapper.updateById(usage) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度更新失败");
            }
        }

        InterviewQuotaReservation reservation = new InterviewQuotaReservation();
        reservation.setReservationKey(reservationKey);
        reservation.setUserId(userId);
        reservation.setUsageMonth(usageMonth);
        reservation.setStatus(STATUS_RESERVED);
        reservation.setCounted(Boolean.TRUE);
        insertReservation(reservation);
        return buildReservationDTO(lockedUser, reservation, nextUsed, limit, false);
    }

    /**
     * 确认额度预占；已确认或旁路记录按幂等返回，已释放记录返回 409 冲突。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 确认后的预占状态
     */
    @Transactional(rollbackFor = Exception.class)
    public InterviewQuotaReservationDTO confirmInterviewQuota(String reservationKey) {
        if (reservationKey == null || reservationKey.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "额度预占键非法");
        }
        InterviewQuotaReservation snapshot = reservationMapper.selectByReservationKey(reservationKey);
        if (snapshot == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "额度预占记录不存在");
        }
        User lockedUser = userMapper.selectByIdForUpdate(snapshot.getUserId());
        if (lockedUser == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        InterviewQuotaReservation reservation = reservationMapper.selectByReservationKeyForUpdate(reservationKey);
        if (reservation == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "额度预占记录不存在");
        }
        if (STATUS_BYPASSED.equals(reservation.getStatus()) || STATUS_CONFIRMED.equals(reservation.getStatus())) {
            return toReservationDTO(lockedUser, reservation);
        }
        if (STATUS_RELEASED.equals(reservation.getStatus())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT, "已释放的额度预占无法确认");
        }
        reservation.setStatus(STATUS_CONFIRMED);
        if (reservationMapper.updateById(reservation) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "额度预占确认失败");
        }
        return toReservationDTO(lockedUser, reservation);
    }

    /**
     * 释放尚未确认的额度预占并返还月度次数；已释放或旁路记录幂等返回，已确认记录返回 409 冲突。
     *
     * @param reservationKey 预占唯一幂等键
     * @return 释放后的预占状态
     */
    @Transactional(rollbackFor = Exception.class)
    public InterviewQuotaReservationDTO releaseInterviewQuota(String reservationKey) {
        if (reservationKey == null || reservationKey.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "额度预占键非法");
        }
        InterviewQuotaReservation snapshot = reservationMapper.selectByReservationKey(reservationKey);
        if (snapshot == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "额度预占记录不存在");
        }
        User lockedUser = userMapper.selectByIdForUpdate(snapshot.getUserId());
        if (lockedUser == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        InterviewQuotaReservation reservation = reservationMapper.selectByReservationKeyForUpdate(reservationKey);
        if (reservation == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "额度预占记录不存在");
        }
        if (STATUS_BYPASSED.equals(reservation.getStatus()) || STATUS_RELEASED.equals(reservation.getStatus())) {
            return toReservationDTO(lockedUser, reservation);
        }
        if (STATUS_CONFIRMED.equals(reservation.getStatus())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT, "已确认的额度预占无法释放");
        }
        int usedAfter = currentUsage(reservation.getUserId(), reservation.getUsageMonth());
        if (Boolean.TRUE.equals(reservation.getCounted())) {
            InterviewQuotaUsage usage = quotaUsageMapper.selectByUserAndMonthForUpdate(
                    reservation.getUserId(), reservation.getUsageMonth());
            if (usage != null && usage.getUsedCount() != null && usage.getUsedCount() > 0) {
                usedAfter = usage.getUsedCount() - 1;
                usage.setUsedCount(usedAfter);
                if (quotaUsageMapper.updateById(usage) != 1) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度返还失败");
                }
            }
        }
        reservation.setStatus(STATUS_RELEASED);
        if (reservationMapper.updateById(reservation) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "额度预占释放失败");
        }
        boolean unlimited = isAdmin(lockedUser);
        int limit = unlimited ? -1 : monthlyLimit(lockedUser);
        return buildReservationDTO(lockedUser, reservation, usedAfter, limit, unlimited);
    }

    /**
     * 插入预占记录并将唯一键冲突转换为 409 幂等冲突以触发事务回滚。
     *
     * @param reservation 待插入的预占记录
     */
    private void insertReservation(InterviewQuotaReservation reservation) {
        try {
            if (reservationMapper.insert(reservation) != 1) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "额度预占记录写入失败");
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT);
        }
    }

    /**
     * 将用户当前权益与月度额度转换为内部会员状态 DTO。
     *
     * @param user 目标用户
     * @return 会员状态 DTO
     */
    private MembershipStatusDTO toMembershipStatusDTO(User user) {
        LocalDate usageMonth = currentUsageMonth();
        int used = currentUsage(user.getId(), usageMonth);
        boolean active = isActiveMember(user);
        boolean unlimited = isAdmin(user);
        PlatformProperties.Membership membership = properties.getMembership();
        int limit = unlimited ? -1 : active
                ? membership.getMemberMonthlyInterviews()
                : membership.getFreeMonthlyInterviews();
        Instant memberExpireAt = user.getMemberExpireAt() == null
                ? null
                : user.getMemberExpireAt().atZone(BUSINESS_ZONE).toInstant();
        return new MembershipStatusDTO(
                user.getId(),
                active,
                memberExpireAt,
                usageMonth,
                used,
                limit,
                unlimited ? -1 : Math.max(limit - used, 0),
                membership.getMemberMonthlyInterviews(),
                unlimited);
    }

    /**
     * 按数据库实时额度将预占记录转换为契约 DTO。
     *
     * @param user 目标用户
     * @param reservation 预占记录
     * @return 预占结果 DTO
     */
    private InterviewQuotaReservationDTO toReservationDTO(User user, InterviewQuotaReservation reservation) {
        boolean unlimited = isAdmin(user) || STATUS_BYPASSED.equals(reservation.getStatus());
        int used = currentUsage(reservation.getUserId(), reservation.getUsageMonth());
        int limit = unlimited ? -1 : monthlyLimit(user);
        return buildReservationDTO(user, reservation, used, limit, unlimited);
    }

    /**
     * 根据给定的额度值组装预占结果 DTO。
     *
     * @param user 目标用户
     * @param reservation 预占记录
     * @param usedCount 已使用次数
     * @param limit 上限
     * @param unlimited 是否不限次数
     * @return 预占结果 DTO
     */
    private InterviewQuotaReservationDTO buildReservationDTO(
            User user,
            InterviewQuotaReservation reservation,
            int usedCount,
            int limit,
            boolean unlimited) {
        int remaining = unlimited ? -1 : Math.max(limit - usedCount, 0);
        return new InterviewQuotaReservationDTO(
                reservation.getReservationKey(),
                user.getId(),
                reservation.getStatus(),
                reservation.getUsageMonth(),
                usedCount,
                limit,
                remaining,
                unlimited);
    }

    /**
     * 获取当前自然月首日（Asia/Shanghai）。
     *
     * @return 当月首日
     */
    private LocalDate currentUsageMonth() {
        return LocalDate.now(BUSINESS_ZONE).withDayOfMonth(1);
    }

    /**
     * 查询指定用户月份的已使用额度，不存在记录时返回 0。
     *
     * @param userId 用户 ID
     * @param usageMonth 自然月首日
     * @return 已使用次数
     */
    private int currentUsage(Long userId, LocalDate usageMonth) {
        InterviewQuotaUsage usage = quotaUsageMapper.selectByUserAndMonth(userId, usageMonth);
        return usage == null || usage.getUsedCount() == null ? 0 : usage.getUsedCount();
    }

    /**
     * 计算非管理员用户当前的月度面试次数上限。
     *
     * @param user 目标用户
     * @return 月度上限
     */
    private int monthlyLimit(User user) {
        PlatformProperties.Membership membership = properties.getMembership();
        return isActiveMember(user)
                ? membership.getMemberMonthlyInterviews()
                : membership.getFreeMonthlyInterviews();
    }

    /**
     * 判断用户会员是否仍在有效期内。
     *
     * @param user 目标用户
     * @return 有效会员返回 true
     */
    private boolean isActiveMember(User user) {
        return user != null && user.getMemberExpireAt() != null
                && user.getMemberExpireAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
    }

    /**
     * 判断用户是否为管理员。
     *
     * @param user 目标用户
     * @return 管理员返回 true
     */
    private boolean isAdmin(User user) {
        return user != null && UserRoleEnum.ADMIN.getValue().equals(user.getUserRole());
    }
}
