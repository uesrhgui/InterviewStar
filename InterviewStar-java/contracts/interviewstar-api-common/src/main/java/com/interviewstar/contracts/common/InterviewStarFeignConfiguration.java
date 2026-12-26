package com.interviewstar.contracts.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * OpenFeign 公共配置，统一追踪头、错误解码和默认禁用自动重试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration(proxyBeanMethods = false)
public class InterviewStarFeignConfiguration {

    /**
     * 创建追踪头与服务级内部凭据传播拦截器。
     *
     * @param environment Spring 环境
     * @return Feign 请求拦截器
     */
    @Bean
    public RequestInterceptor interviewStarFeignTraceRequestInterceptor(Environment environment) {
        String callerService = environment.getProperty("spring.application.name", "unknown-service");
        String internalToken = environment.getProperty("platform.internal.token", "");
        return new FeignTraceRequestInterceptor(callerService, internalToken);
    }

    /**
     * 创建统一远端错误解码器。
     *
     * @param objectMapper JSON 解析器
     * @return Feign 错误解码器
     */
    @Bean
    public ErrorDecoder interviewStarFeignErrorDecoder(ObjectMapper objectMapper) {
        return new InterviewStarFeignErrorDecoder(objectMapper);
    }

    /**
     * 默认禁用 Feign 自动重试，由业务幂等规则决定是否重试。
     *
     * @return 永不自动重试策略
     */
    @Bean
    public Retryer interviewStarFeignRetryer() {
        return Retryer.NEVER_RETRY;
    }
}
