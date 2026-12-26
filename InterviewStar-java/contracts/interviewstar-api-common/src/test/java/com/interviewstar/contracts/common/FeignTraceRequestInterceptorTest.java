package com.interviewstar.contracts.common;

import feign.RequestTemplate;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feign 追踪头拦截器测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class FeignTraceRequestInterceptorTest {

    /**
     * 验证已有 traceId 会被透传，并写入调用方服务名。
     */
    @Test
    void propagatesTraceIdAndCallerService() {
        MDC.put("traceId", "trace-12345678");
        FeignTraceRequestInterceptor interceptor =
                new FeignTraceRequestInterceptor("interviewstar-gateway");
        RequestTemplate template = new RequestTemplate();

        try {
            interceptor.apply(template);
        } finally {
            MDC.clear();
        }

        assertThat(template.headers().get(InternalHeaders.TRACE_ID))
                .containsExactly("trace-12345678");
        assertThat(template.headers().get(InternalHeaders.CALLER_SERVICE))
                .containsExactly("interviewstar-gateway");
        assertThat(template.headers()).doesNotContainKey(InternalHeaders.INTERNAL_TOKEN);
    }

    /**
     * 验证配置内部凭据后会写入 X-Internal-Token 请求头。
     */
    @Test
    void propagatesInternalTokenWhenConfigured() {
        MDC.put("traceId", "trace-87654321");
        FeignTraceRequestInterceptor interceptor =
                new FeignTraceRequestInterceptor("interviewstar-billing", "internal-secret-token");
        RequestTemplate template = new RequestTemplate();

        try {
            interceptor.apply(template);
        } finally {
            MDC.clear();
        }

        assertThat(template.headers().get(InternalHeaders.INTERNAL_TOKEN))
                .containsExactly("internal-secret-token");
        assertThat(template.headers().get(InternalHeaders.CALLER_SERVICE))
                .containsExactly("interviewstar-billing");
    }
}
