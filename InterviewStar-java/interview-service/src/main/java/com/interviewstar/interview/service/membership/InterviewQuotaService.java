package com.interviewstar.interview.service.membership;

import com.interviewstar.contracts.common.RemoteServiceException;
import com.interviewstar.contracts.identity.IdentityAccessClient;
import com.interviewstar.contracts.identity.InterviewQuotaReservationDTO;
import com.interviewstar.contracts.identity.InterviewQuotaReservationRequest;
import com.interviewstar.interview.common.exception.BusinessException;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.common.trace.TraceContext;
import com.interviewstar.interview.model.entity.users.User;
import com.interviewstar.interview.model.enums.users.UserRoleEnum;
import feign.FeignException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 面试月度额度服务，通过 Identity 内部契约执行预占、确认和释放，不再直接写入额度表。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterviewQuotaService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final IdentityAccessClient identityAccessClient;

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
     * 在创建面试前通过 Identity 服务预占一次月度额度。
     *
     * @param userId 当前用户 ID
     * @param reservationKey 预占唯一幂等键
     * @return 预占结果
     */
    public InterviewQuotaReservationDTO reserveInterviewQuota(Long userId, String reservationKey) {
        if (userId == null || userId <= 0 || reservationKey == null || reservationKey.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        try {
            InterviewQuotaReservationDTO reservation = identityAccessClient.reserveInterviewQuota(
                    userId, new InterviewQuotaReservationRequest(reservationKey));
            if (reservation == null) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度预占响应为空");
            }
            return reservation;
        } catch (RemoteServiceException exception) {
            throw mapRemoteException(exception);
        } catch (FeignException exception) {
            log.error("Identity quota reserve failed userId={} key={} status={} traceId={}",
                    userId, reservationKey, exception.status(), TraceContext.currentOrNew());
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "面试额度服务暂不可用，请稍后重试");
        }
    }

    /**
     * 在面试会话提交成功后确认额度预占；遇瞬时异常重试一次，仍失败则告警但不回滚已创建会话。
     *
     * @param reservationKey 预占唯一幂等键
     */
    public void confirmInterviewQuota(String reservationKey) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                identityAccessClient.confirmInterviewQuota(reservationKey);
                return;
            } catch (Exception exception) {
                if (attempt == 2) {
                    log.error("Identity quota confirm failed after retry key={} traceId={} error={}",
                            reservationKey, TraceContext.currentOrNew(), exception.getMessage());
                } else {
                    log.warn("Identity quota confirm retrying key={} traceId={} error={}",
                            reservationKey, TraceContext.currentOrNew(), exception.getMessage());
                }
            }
        }
    }

    /**
     * 在面试会话创建失败时尽力释放尚未确认的额度预占，避免掩盖原始创建异常。
     *
     * @param reservationKey 预占唯一幂等键
     */
    public void releaseInterviewQuota(String reservationKey) {
        try {
            identityAccessClient.releaseInterviewQuota(reservationKey);
        } catch (Exception exception) {
            log.error("Identity quota release failed key={} traceId={} error={}",
                    reservationKey, TraceContext.currentOrNew(), exception.getMessage());
        }
    }

    /**
     * 将 Identity 远端业务异常映射为当前服务的统一业务异常。
     *
     * @param exception 远端服务异常
     * @return 对应的平台业务异常
     */
    private BusinessException mapRemoteException(RemoteServiceException exception) {
        int code = exception.getCode();
        if (code == ErrorCode.INTERVIEW_QUOTA_EXCEEDED.getCode()) {
            return new BusinessException(ErrorCode.INTERVIEW_QUOTA_EXCEEDED, exception.getMessage());
        }
        if (code == ErrorCode.NOT_LOGIN_ERROR.getCode()) {
            return new BusinessException(ErrorCode.NOT_LOGIN_ERROR, exception.getMessage());
        }
        if (code == ErrorCode.PARAMS_ERROR.getCode()) {
            return new BusinessException(ErrorCode.PARAMS_ERROR, exception.getMessage());
        }
        if (code == ErrorCode.IDEMPOTENCY_CONFLICT.getCode()) {
            return new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT, exception.getMessage());
        }
        log.warn("Identity quota remote error code={} traceId={} message={}",
                code, exception.getTraceId(), exception.getMessage());
        return new BusinessException(ErrorCode.OPERATION_ERROR, exception.getMessage());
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
