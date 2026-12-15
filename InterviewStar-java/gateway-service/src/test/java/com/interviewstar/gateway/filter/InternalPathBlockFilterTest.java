package com.interviewstar.gateway.filter;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/**
 * 内部路径隔离过滤器测试，验证内部请求被拒绝、普通 API 正常放行。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InternalPathBlockFilterTest {

    private final InternalPathBlockFilter filter = new InternalPathBlockFilter();

    /**
     * 验证 `/internal` 请求直接返回 404 且不进入后续链。
     */
    @Test
    void blocksInternalPath() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/internal/v1/questions").build());
        AtomicBoolean invoked = new AtomicBoolean();
        GatewayFilterChain chain = current -> {
            invoked.set(true);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        org.assertj.core.api.Assertions.assertThat(exchange.getResponse().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        org.assertj.core.api.Assertions.assertThat(invoked).isFalse();
    }

    /**
     * 验证普通 API 路径继续执行后续过滤链。
     */
    @Test
    void allowsPublicApiPath() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/user/login").build());
        AtomicBoolean invoked = new AtomicBoolean();
        GatewayFilterChain chain = current -> {
            invoked.set(true);
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        org.assertj.core.api.Assertions.assertThat(invoked).isTrue();
        org.assertj.core.api.Assertions.assertThat(exchange.getResponse().getStatusCode()).isNull();
    }
}
