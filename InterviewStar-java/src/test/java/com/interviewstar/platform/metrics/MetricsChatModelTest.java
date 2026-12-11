package com.interviewstar.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * ChatModel 指标装饰器测试，验证委托真实模型、成功计数与失败计数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class MetricsChatModelTest {

    private static final String DECORATOR = "com.interviewstar.platform.metrics.MetricsChatModel";

    private SimpleMeterRegistry registry;
    private ChatModel delegate;
    private ChatModel model;

    /**
     * 创建真实装饰器包裹可控模型。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        registry = new SimpleMeterRegistry();
        delegate = mock(ChatModel.class);
        Class<?> type;
        try {
            type = Class.forName(DECORATOR);
        } catch (ClassNotFoundException exception) {
            Assertions.fail("缺少 MetricsChatModel 实现", exception);
            return;
        }
        Class<?> metricsType;
        try {
            metricsType = Class.forName("com.interviewstar.platform.metrics.PlatformMetrics");
        } catch (ClassNotFoundException exception) {
            Assertions.fail("缺少 PlatformMetrics 实现", exception);
            return;
        }
        Object metrics = metricsType.getConstructor(io.micrometer.core.instrument.MeterRegistry.class)
                .newInstance(registry);
        model = (ChatModel) type.getConstructor(ChatModel.class, metricsType).newInstance(delegate, metrics);
    }

    /**
     * 验证成功调用返回原响应并记录成功计数。
     */
    @Test
    void successfulCallDelegatesAndCountsSuccess() {
        ChatResponse response = new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        when(delegate.call(any(Prompt.class))).thenReturn(response);

        assertThat(model.call(new Prompt("hi"))).isSameAs(response);
        assertThat(registry.get("interviewstar.llm.calls").tag("result", "success").counter().count()).isEqualTo(1);
        assertThat(registry.get("interviewstar.llm.latency").timer().count()).isEqualTo(1);
    }

    /**
     * 验证异常透传并记录失败计数。
     */
    @Test
    void failedCallPropagatesAndCountsFailure() {
        when(delegate.call(any(Prompt.class))).thenThrow(new IllegalStateException("模型超时"));

        assertThatThrownBy(() -> model.call(new Prompt("hi")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("模型超时");
        assertThat(registry.get("interviewstar.llm.calls").tag("result", "failure").counter().count()).isEqualTo(1);
        assertThat(registry.get("interviewstar.llm.latency").timer().count()).isEqualTo(1);
        assertThat(registry.get("interviewstar.llm.latency").timer().totalTime(TimeUnit.MILLISECONDS))
                .isGreaterThanOrEqualTo(0);
    }
}
