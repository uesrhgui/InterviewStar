package com.interviewstar.platform.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * 平台核心指标组件，统一登记 LLM、索引重建、outbox、导入队列和 WebSocket 会话指标。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class PlatformMetrics {

    private final MeterRegistry registry;
    private final AtomicLong outboxBacklog = new AtomicLong();
    private final AtomicInteger wsActiveSessions = new AtomicInteger();

    /**
     * 创建指标组件并登记常驻计量器。
     *
     * @param registry Micrometer 注册表
     */
    public PlatformMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder("interviewstar.outbox.backlog", outboxBacklog, AtomicLong::get)
                .description("尚未完成的索引 outbox 事件数量")
                .register(registry);
        Gauge.builder("interviewstar.ws.sessions", wsActiveSessions, AtomicInteger::get)
                .description("当前活跃面试 WebSocket 会话数量")
                .register(registry);
    }

    /**
     * 记录一次 LLM 调用耗时和成功/失败结果。
     *
     * @param durationMs 耗时毫秒
     * @param success 是否成功
     */
    public void recordLlmCall(long durationMs, boolean success) {
        registry.counter("interviewstar.llm.calls", "result", success ? "success" : "failure").increment();
        registry.timer("interviewstar.llm.latency").record(Math.max(0, durationMs), TimeUnit.MILLISECONDS);
    }

    /**
     * 更新索引 outbox 积压数量。
     *
     * @param pending 未完成事件数
     */
    public void setOutboxBacklog(long pending) {
        outboxBacklog.set(Math.max(0, pending));
    }

    /**
     * 更新活跃 WebSocket 会话数量。
     *
     * @param active 活跃会话数
     */
    public void setWsActiveSessions(int active) {
        wsActiveSessions.set(Math.max(0, active));
    }

    /**
     * 记录一次全量索引重建的耗时和结果。
     *
     * @param durationMs 耗时毫秒
     * @param success 是否成功
     */
    public void recordIndexRebuild(long durationMs, boolean success) {
        registry.counter("interviewstar.index.rebuild", "result", success ? "success" : "failure").increment();
        registry.timer("interviewstar.index.rebuild.latency").record(Math.max(0, durationMs), TimeUnit.MILLISECONDS);
    }

    /**
     * 绑定有界导入执行器，登记活动线程和排队任务数量。
     *
     * @param executor 导入线程池
     */
    public void bindImportExecutor(ThreadPoolExecutor executor) {
        if (registry.find("interviewstar.import.active").gauge() == null) {
            Gauge.builder("interviewstar.import.active", executor, ThreadPoolExecutor::getActiveCount)
                    .description("正在执行导入任务的线程数")
                    .register(registry);
        }
        if (registry.find("interviewstar.import.queued").gauge() == null) {
            Gauge.builder("interviewstar.import.queued", executor, pool -> pool.getQueue().size())
                    .description("导入执行器排队任务数")
                    .register(registry);
        }
    }
}
