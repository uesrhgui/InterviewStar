package com.interviewstar.identity.aop;

import com.interviewstar.contracts.admin.AdminAuditClient;
import com.interviewstar.contracts.admin.AdminOperationEventDTO;
import com.interviewstar.identity.common.response.BaseResponse;
import com.interviewstar.identity.common.trace.TraceContext;
import com.interviewstar.identity.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 管理员审计切面，拦截标注 {@link AuditLog} 的方法并通过既有 AdminAuditClient 上报事件。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditLogAspect {

    private static final int MAX_SHORT_TEXT = 512;
    private static final int MAX_USER_AGENT = 512;

    private final AdminAuditClient adminAuditClient;

    /**
     * 环绕执行带审计注解的方法，成功和失败均上报事件且审计失败不影响原业务。
     *
     * @param joinPoint 目标方法连接点
     * @param auditLog 目标方法上的审计注解
     * @return 目标方法执行结果
     * @throws Throwable 目标方法抛出的异常，记录后继续向外传播
     */
    @Around("@annotation(auditLog)")
    public Object audit(ProceedingJoinPoint joinPoint, AuditLog auditLog) throws Throwable {
        UserPrincipal admin = currentAdmin();
        HttpServletRequest request = currentRequest();
        if (admin == null || request == null) {
            return joinPoint.proceed();
        }
        long startedAt = System.nanoTime();
        String traceId = TraceContext.currentOrNew();
        try {
            Object result = joinPoint.proceed();
            recordSafely(joinPoint, auditLog, admin, request, traceId, startedAt,
                    "SUCCESS", null, result);
            log.info("identity audit outcome=SUCCESS action={} resource={} traceId={} cost={}ms",
                    auditLog.action(), auditLog.resource(), traceId, elapsedMillis(startedAt));
            return result;
        } catch (Throwable throwable) {
            recordSafely(joinPoint, auditLog, admin, request, traceId, startedAt,
                    "FAILED", throwable.getMessage(), null);
            log.warn("identity audit outcome=FAILURE action={} resource={} traceId={} cost={}ms exception={}",
                    auditLog.action(), auditLog.resource(), traceId, elapsedMillis(startedAt),
                    throwable.getClass().getSimpleName());
            throw throwable;
        }
    }

    /**
     * 安全上报操作事件，审计失败时只输出告警，不影响原业务结果。
     *
     * @param joinPoint 控制器连接点
     * @param auditLog 审计注解
     * @param admin 当前管理员
     * @param request HTTP 请求
     * @param traceId 追踪号
     * @param startedAt 开始纳秒
     * @param resultStatus 结果状态
     * @param errorMessage 失败信息
     * @param result 方法返回值
     */
    private void recordSafely(ProceedingJoinPoint joinPoint, AuditLog auditLog, UserPrincipal admin,
            HttpServletRequest request, String traceId, long startedAt, String resultStatus,
            String errorMessage, Object result) {
        try {
            AdminOperationEventDTO event = new AdminOperationEventDTO(
                    admin.userId(),
                    truncate(admin.username(), 64),
                    auditLog.action(),
                    auditLog.resource(),
                    extractResourceId(result, joinPoint.getArgs(), request),
                    truncate(resolveDescription(auditLog), MAX_SHORT_TEXT),
                    request.getMethod(),
                    truncate(request.getRequestURI(), MAX_SHORT_TEXT),
                    resultStatus,
                    truncate(errorMessage, MAX_SHORT_TEXT),
                    elapsedMillis(startedAt),
                    truncate(request.getRemoteAddr(), 64),
                    truncate(request.getHeader("User-Agent"), MAX_USER_AGENT),
                    truncate(traceId, 64),
                    Instant.now());
            adminAuditClient.record(event);
        } catch (Throwable auditError) {
            log.error("identity audit persistence failed traceId={} action={} resource={} error={}",
                    traceId, auditLog.action(), auditLog.resource(),
                    auditError.getClass().getSimpleName());
        }
    }

    /**
     * 从响应、路径或请求参数中提取资源 ID 快照。
     *
     * @param result 控制器返回值
     * @param args 方法参数
     * @param request HTTP 请求
     * @return 资源 ID，无法识别时为 null
     */
    private String extractResourceId(Object result, Object[] args, HttpServletRequest request) {
        String path = request.getRequestURI();
        String[] segments = path.split("/");
        for (int i = segments.length - 1; i >= 0; i--) {
            if (segments[i].matches("\\d+")) {
                return segments[i];
            }
        }
        if (result instanceof BaseResponse<?> response && response.getData() instanceof Number number) {
            return String.valueOf(number.longValue());
        }
        for (Object arg : args) {
            if (arg == null) {
                continue;
            }
            Method method = ReflectionUtils.findMethod(arg.getClass(), "getId");
            if (method == null || method.getParameterCount() != 0) {
                continue;
            }
            ReflectionUtils.makeAccessible(method);
            Object value = ReflectionUtils.invokeMethod(method, arg);
            if (value instanceof Number number) {
                return String.valueOf(number.longValue());
            }
        }
        return null;
    }

    /**
     * 构建操作摘要，未显式提供时使用动作和资源编码。
     *
     * @param auditLog 审计注解
     * @return 中文或编码摘要
     */
    private String resolveDescription(AuditLog auditLog) {
        if (auditLog.description() == null || auditLog.description().isBlank()) {
            return auditLog.action() + " " + auditLog.resource();
        }
        return auditLog.description();
    }

    /**
     * 获取当前管理员，只有 ADMIN 角色的请求才记录管理员操作日志。
     *
     * @return 管理员主体，非管理员时为 null
     */
    private UserPrincipal currentAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !(authentication.getPrincipal() instanceof UserPrincipal principal)
                || !"ADMIN".equals(principal.role())) {
            return null;
        }
        return principal;
    }

    /**
     * 获取当前 HTTP 请求，非 Web 场景返回 null。
     *
     * @return 当前请求
     */
    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    /**
     * 截断字符串到数据库列上限，空值保持为空。
     *
     * @param value 原始文本
     * @param maxLength 最大长度
     * @return 截断后的文本
     */
    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    /**
     * 计算从起始纳秒时刻到当前时刻的毫秒耗时。
     *
     * @param startedAt 起始时刻的纳秒时间戳
     * @return 经过的毫秒数
     */
    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }
}
