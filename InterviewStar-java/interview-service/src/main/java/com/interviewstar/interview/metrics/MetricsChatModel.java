package com.interviewstar.interview.metrics;

import java.util.concurrent.TimeUnit;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.StreamingChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

/**
 * ChatModel 指标装饰器，委托真实模型并记录每次调用耗时与成功失败结果。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class MetricsChatModel implements ChatModel {

    private final ChatModel delegate;
    private final PlatformMetrics metrics;

    /**
     * 创建指标装饰器。
     *
     * @param delegate 真实模型
     * @param metrics 指标组件
     */
    public MetricsChatModel(ChatModel delegate, PlatformMetrics metrics) {
        this.delegate = delegate;
        this.metrics = metrics;
    }

    /**
     * 调用真实模型并记录耗时；异常原样透传且计入失败。
     *
     * @param prompt 提示词
     * @return 模型响应
     */
    @Override
    public ChatResponse call(Prompt prompt) {
        long start = System.nanoTime();
        try {
            ChatResponse response = delegate.call(prompt);
            metrics.recordLlmCall(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), true);
            return response;
        } catch (RuntimeException exception) {
            metrics.recordLlmCall(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), false);
            throw exception;
        }
    }

    /**
     * 流式调用直接委托，不重复计数非流式指标。
     *
     * @param prompt 提示词
     * @return 响应流
     */
    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return delegate.stream(prompt);
    }

    /**
     * 返回真实模型默认选项。
     *
     * @return 默认选项
     */
    @Override
    public ChatOptions getDefaultOptions() {
        return delegate.getDefaultOptions();
    }
}
