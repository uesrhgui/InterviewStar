package com.interviewstar.interview.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/**
 * 面试服务核心指标组件，登记 LLM 调用和 WebSocket 活跃会话指标。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class PlatformMetrics {

    private final MeterRegistry registry;
    private final AtomicInteger wsActiveSessions = new AtomicInteger();

    /**
     * 创建指标组件并登记常驻计量器。
     *
     * @param registry Micrometer 注册表
     */
    public PlatformMetrics(MeterRegistry registry) {
        this.registry = registry;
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
     * 更新活跃 WebSocket 会话数量。
     *
     * @param active 活跃会话数
     */
    public void setWsActiveSessions(int active) {
        wsActiveSessions.set(Math.max(0, active));
    }
}
