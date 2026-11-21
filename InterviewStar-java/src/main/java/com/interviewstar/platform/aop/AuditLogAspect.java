package com.interviewstar.platform.aop;

import com.interviewstar.platform.common.trace.TraceContext;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

@Slf4j
@Aspect
@Component
public class AuditLogAspect {

    @Around("@annotation(auditLog)")
    public Object audit(ProceedingJoinPoint joinPoint, AuditLog auditLog) throws Throwable {
        long startedAt = System.nanoTime();
        String traceId = TraceContext.currentOrNew();
        try {
            Object result = joinPoint.proceed();
            log.info("audit outcome=SUCCESS action={} resource={} traceId={} cost={}ms",
                    auditLog.action(), auditLog.resource(), traceId, elapsedMillis(startedAt));
            return result;
        } catch (Throwable throwable) {
            log.warn("audit outcome=FAILURE action={} resource={} traceId={} cost={}ms exception={}",
                    auditLog.action(), auditLog.resource(), traceId, elapsedMillis(startedAt),
                    throwable.getClass().getSimpleName());
            throw throwable;
        }
    }

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }
}
