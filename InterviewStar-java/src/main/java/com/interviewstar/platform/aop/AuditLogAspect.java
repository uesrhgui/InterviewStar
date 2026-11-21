package com.interviewstar.platform.aop;

import com.interviewstar.platform.common.trace.TraceContext;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * 审计日志切面，拦截标注 {@link AuditLog} 的方法并记录执行结果、耗时与追踪号。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Aspect
@Component
public class AuditLogAspect {

    /**
     * 环绕执行带审计注解的方法，成功时记录 INFO 日志，异常时记录 WARN 日志并原样抛出。
     *
     * @param joinPoint 目标方法连接点
     * @param auditLog 目标方法上的审计注解
     * @return 目标方法执行结果
     * @throws Throwable 目标方法抛出的异常，记录后继续向外传播
     */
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
