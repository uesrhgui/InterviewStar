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
    }
}
