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

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RequestLogAspect {

    private final PlatformProperties properties;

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

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }
}
