package com.interviewstar.interview.config;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * 指标配置，为所有 Micrometer 指标补充应用名与环境标签。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class MetricsConfig {

    /**
     * 注册通用指标标签定制器，附加服务名与激活环境标识。
     *
     * @param properties 平台配置
     * @param environment Spring 环境信息
     * @return Micrometer 注册表定制器
     */
    @Bean
    public MeterRegistryCustomizer<MeterRegistry> commonMetricsTags(
            PlatformProperties properties, Environment environment) {
        String profile = String.join(",", environment.getActiveProfiles());
        return registry -> registry.config().commonTags(
                "application", properties.getServiceName(),
                "profile", profile.isBlank() ? "default" : profile);
    }
}
