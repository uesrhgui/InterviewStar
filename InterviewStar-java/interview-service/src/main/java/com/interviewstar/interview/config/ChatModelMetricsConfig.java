package com.interviewstar.interview.config;

import com.interviewstar.interview.metrics.MetricsChatModel;
import com.interviewstar.interview.metrics.PlatformMetrics;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ChatModel 指标配置，用后置处理器原地包装 DashScope 模型，避免新增第二个 ChatModel Bean。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class ChatModelMetricsConfig {

    /**
     * 创建 ChatModel 包装后置处理器，测试替身与已包装模型保持原样。
     *
     * @param metricsProvider 延迟获取的指标组件
     * @return Bean 后置处理器
     */
    @Bean
    static BeanPostProcessor chatModelMetricsPostProcessor(
            ObjectProvider<PlatformMetrics> metricsProvider) {
        return new BeanPostProcessor() {
            /**
             * 包装尚未受测的 ChatModel。
             *
             * @param bean 原 Bean
             * @param beanName Bean 名称
             * @return 包装后 Bean 或原 Bean
             */
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof ChatModel chatModel && !(bean instanceof MetricsChatModel)) {
                    return new MetricsChatModel(chatModel, metricsProvider.getObject());
                }
                return bean;
            }
        };
    }
}
