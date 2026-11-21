package com.interviewstar.platform.aop;

import com.interviewstar.platform.common.trace.TraceContext;
import com.interviewstar.platform.config.PlatformProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 请求日志切面，记录 REST 控制器方法的调用路径、耗时与异常，并标记慢请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RequestLogAspect {

    private final PlatformProperties properties;

    /**
     * 环绕所有 REST 控制器方法，输出请求开始、结束或失败日志，超过阈值时转为慢请求告警。
     *
     * @param joinPoint 控制器方法连接点
     * @return 控制器方法执行结果
     * @throws Throwable 控制器方法抛出的异常，记录后继续向外传播
     */
    @Around("@within(org.springframework.web.bind.annotation.RestController)")
    public Object logRequest(ProceedingJoinPoint joinPoint) throws Throwable {
        long startedAt = System.nanoTime();
        String method = joinPoint.getSignature().getDeclaringType().getSimpleName()
                + "." + joinPoint.getSignature().getName();
        HttpServletRequest request = currentRequest();
        String path = request == null ? "scheduler" : request.getRequestURI();
        String httpMethod = request == null ? "INTERNAL" : request.getMethod();
        String traceId = TraceContext.currentOrNew();

        log.info("request start traceId={} method={} path={}", traceId, httpMethod, path);
        try {
            Object result = joinPoint.proceed();
            long costMs = elapsedMillis(startedAt);
            if (costMs >= properties.getSlowRequestThreshold().toMillis()) {
                log.warn("request slow traceId={} handler={} cost={}ms", traceId, method, costMs);
            } else {
                log.info("request end traceId={} handler={} cost={}ms", traceId, method, costMs);
            }
            return result;
        } catch (Throwable throwable) {
            long costMs = elapsedMillis(startedAt);
            log.warn("request failed traceId={} handler={} cost={}ms exception={}",
                    traceId, method, costMs, throwable.getClass().getSimpleName());
            throw throwable;
        }
    }

    /**
     * 获取当前线程绑定的 HTTP 请求，非 Web 调用场景下返回 null。
     *
     * @return 当前请求对象，无法获取时为 null
     */
    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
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
