package com.interviewstar.gateway.filter;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Gateway 请求限流过滤器测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class RateLimitGatewayFilterTest {

    /**
     * 验证同一客户端超过每分钟上限后返回 429，健康检查不受限。
     */
    @Test
    void limitsRequestsByRemoteAddressButExemptsHealth() {
        RateLimitGatewayFilter filter = new RateLimitGatewayFilter(true, 2);
        AtomicInteger invoked = new AtomicInteger();
        GatewayFilterChain chain = exchange -> {
            invoked.incrementAndGet();
            return Mono.empty();
        };

        StepVerifier.create(filter.filter(exchange("/api/v1/system/ping"), chain))
                .verifyComplete();
        StepVerifier.create(filter.filter(exchange("/api/v1/system/ping"), chain))
                .verifyComplete();

        MockServerWebExchange rejected = exchange("/api/v1/system/ping");
        StepVerifier.create(filter.filter(rejected, chain)).verifyComplete();
        assertThat(rejected.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(invoked).hasValue(2);

        StepVerifier.create(filter.filter(exchange("/health"), chain)).verifyComplete();
        assertThat(invoked).hasValue(3);
    }

    /**
     * 创建固定客户端地址的模拟请求。
     *
     * @param path 请求路径
     * @return 模拟网关交换对象
     */
    private MockServerWebExchange exchange(String path) {
        return MockServerWebExchange.from(MockServerHttpRequest.get(path)
                .remoteAddress(new InetSocketAddress("127.0.0.1", 54321))
                .build());
    }
}
