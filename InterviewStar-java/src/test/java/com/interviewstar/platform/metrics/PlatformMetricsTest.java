package com.interviewstar.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 平台指标测试，验证 LLM、outbox、导入队列、WebSocket 和重建指标真实登记与更新。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class PlatformMetricsTest {

    private static final String CLASS_NAME = "com.interviewstar.platform.metrics.PlatformMetrics";

    private SimpleMeterRegistry registry;
    private Object metrics;

    /**
     * 创建真实指标组件，实现缺失时明确失败。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        registry = new SimpleMeterRegistry();
        Class<?> type;
        try {
            type = Class.forName(CLASS_NAME);
        } catch (ClassNotFoundException exception) {
            Assertions.fail("缺少 PlatformMetrics 实现", exception);
            return;
        }
        metrics = type.getConstructor(io.micrometer.core.instrument.MeterRegistry.class).newInstance(registry);
    }

    /**
     * 验证 LLM 成功与失败分别计数，并记录耗时。
     *
     * @throws Exception 反射调用失败时抛出
     */
    @Test
    void recordsLlmLatencyAndOutcomes() throws Exception {
        call("recordLlmCall", new Class<?>[] {long.class, boolean.class}, 120L, true);
        call("recordLlmCall", new Class<?>[] {long.class, boolean.class}, 40L, false);

        assertThat(registry.get("interviewstar.llm.calls").tag("result", "success").counter().count()).isEqualTo(1);
        assertThat(registry.get("interviewstar.llm.calls").tag("result", "failure").counter().count()).isEqualTo(1);
        assertThat(registry.get("interviewstar.llm.latency").timer().count()).isEqualTo(2);
        assertThat(registry.get("interviewstar.llm.latency").timer().totalTime(TimeUnit.MILLISECONDS))
                .isGreaterThanOrEqualTo(160);
    }

    /**
     * 验证 outbox 积压、WebSocket 活跃会话和重建结果可观测。
     *
     * @throws Exception 反射调用失败时抛出
     */
    @Test
    void recordsBacklogSessionsAndRebuildOutcome() throws Exception {
        call("setOutboxBacklog", new Class<?>[] {long.class}, 7L);
        call("setWsActiveSessions", new Class<?>[] {int.class}, 3);
        call("recordIndexRebuild", new Class<?>[] {long.class, boolean.class}, 900L, false);

        assertThat(registry.get("interviewstar.outbox.backlog").gauge().value()).isEqualTo(7);
        assertThat(registry.get("interviewstar.ws.sessions").gauge().value()).isEqualTo(3);
        assertThat(registry.get("interviewstar.index.rebuild").tag("result", "failure").counter().count()).isEqualTo(1);
        assertThat(registry.get("interviewstar.index.rebuild.latency").timer().count()).isEqualTo(1);
    }

    /**
     * 验证导入执行器绑定后队列与活动线程数量随真实线程池变化。
     *
     * @throws Exception 反射调用失败时抛出
     */
    @Test
    void bindsImportExecutorGaugesToRealPool() throws Exception {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(1, 1, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(4));
        CountDownLatch blocking = new CountDownLatch(1);
        try {
            call("bindImportExecutor", new Class<?>[] {ThreadPoolExecutor.class}, pool);
            pool.execute(() -> await(blocking));
            pool.execute(() -> await(blocking));
            pool.execute(() -> await(blocking));

            assertThat(registry.get("interviewstar.import.active").gauge().value()).isEqualTo(1);
            assertThat(registry.get("interviewstar.import.queued").gauge().value()).isEqualTo(2);
        } finally {
            blocking.countDown();
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    /**
     * 阻塞直到释放。
     *
     * @param latch 释放闩
     */
    private void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 调用指标方法。
     *
     * @param name 方法名
     * @param parameterTypes 参数类型
     * @param arguments 实参
     * @throws Exception 调用失败时抛出
     */
    private void call(String name, Class<?>[] parameterTypes, Object... arguments) throws Exception {
        metrics.getClass().getMethod(name, parameterTypes).invoke(metrics, arguments);
    }
}
