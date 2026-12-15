package com.interviewstar.gateway.filter;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/**
 * 追踪号网关过滤器测试，覆盖合法值复用和非法值替换。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class TraceIdGatewayFilterTest {

    private final TraceIdGatewayFilter filter = new TraceIdGatewayFilter();

    /**
     * 验证合法追踪号同时写入下游请求和响应。
     */
    @Test
    void reusesSafeTraceId() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/system/ping")
                        .header(TraceIdGatewayFilter.TRACE_HEADER, "trace-12345678")
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        GatewayFilterChain chain = current -> {
            forwarded.set(current);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        org.assertj.core.api.Assertions.assertThat(exchange.getResponse().getHeaders()
                        .getFirst(TraceIdGatewayFilter.TRACE_HEADER))
                .isEqualTo("trace-12345678");
        org.assertj.core.api.Assertions.assertThat(forwarded.get().getRequest().getHeaders()
                        .getFirst(TraceIdGatewayFilter.TRACE_HEADER))
                .isEqualTo("trace-12345678");
    }

    /**
     * 验证非法追踪号会被替换为安全 UUID。
     */
    @Test
    void replacesUnsafeTraceId() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/system/ping")
                        .header(TraceIdGatewayFilter.TRACE_HEADER, "bad trace id")
                        .build());
        GatewayFilterChain chain = current -> Mono.empty();

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        org.assertj.core.api.Assertions.assertThat(exchange.getResponse().getHeaders()
                        .getFirst(TraceIdGatewayFilter.TRACE_HEADER))
                .matches("[A-Za-z0-9_-]{8,64}");
    }
}
