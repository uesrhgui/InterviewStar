package com.interviewstar.rag.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * RAG 服务指标组件，登记 outbox 积压和索引重建结果指标。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class PlatformMetrics {

    private final MeterRegistry registry;
    private final AtomicLong outboxBacklog = new AtomicLong();

    /**
     * 创建指标组件并登记 outbox 积压 Gauge。
     *
     * @param registry Micrometer 注册表
     */
    public PlatformMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder("interviewstar.outbox.backlog", outboxBacklog, AtomicLong::get)
                .description("尚未完成的索引 outbox 事件数量")
                .register(registry);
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
     * 记录一次全量索引重建的耗时与结果。
     *
     * @param durationMs 耗时毫秒
     * @param success 是否成功
     */
    public void recordIndexRebuild(long durationMs, boolean success) {
        registry.counter("interviewstar.index.rebuild", "result", success ? "success" : "failure").increment();
        registry.timer("interviewstar.index.rebuild.latency")
                .record(Math.max(0, durationMs), TimeUnit.MILLISECONDS);
    }
}
