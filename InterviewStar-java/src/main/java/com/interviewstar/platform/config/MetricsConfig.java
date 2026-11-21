package com.interviewstar.platform.config;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class MetricsConfig {

    @Bean
    public MeterRegistryCustomizer<MeterRegistry> commonMetricsTags(
            PlatformProperties properties, Environment environment) {
        String profile = String.join(",", environment.getActiveProfiles());
        return registry -> registry.config().commonTags(
                "application", properties.getServiceName(),
                "profile", profile.isBlank() ? "default" : profile);
    }
}
