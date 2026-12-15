package com.interviewstar.gateway.filter;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 单实例请求限流过滤器，按客户端地址限制每分钟进入 Gateway 的请求数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class RateLimitGatewayFilter implements GlobalFilter, Ordered {

    private static final long WINDOW_MILLIS = Duration.ofMinutes(1).toMillis();
    private static final String HEALTH_PATH = "/health";
    private static final String ACTUATOR_PREFIX = "/actuator";
    private final boolean enabled;
    private final int limitPerMinute;
    private final Cache<String, WindowCounter> counters;

    /**
     * 创建请求限流过滤器。
     *
     * @param enabled 是否启用限流
     * @param limitPerMinute 每客户端每分钟请求上限
     */
    public RateLimitGatewayFilter(
            @Value("${GATEWAY_RATE_LIMIT_ENABLED:true}") boolean enabled,
            @Value("${GATEWAY_RATE_LIMIT_PER_MINUTE:300}") int limitPerMinute) {
        this.enabled = enabled;
        this.limitPerMinute = Math.max(1, limitPerMinute);
        this.counters = Caffeine.newBuilder()
                .expireAfterAccess(Duration.ofMinutes(2))
                .maximumSize(100_000)
                .build();
    }

    /**
     * 对普通业务请求执行固定窗口限流，健康探针和 Actuator 不受影响。
     *
     * @param exchange 当前网关交换对象
     * @param chain 后续过滤链
     * @return 过滤处理结果
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (!enabled || path.equals(HEALTH_PATH) || path.startsWith(ACTUATOR_PREFIX)) {
            return chain.filter(exchange);
        }

        String clientKey = resolveClientKey(exchange);
        WindowCounter counter = counters.get(clientKey, ignored -> new WindowCounter());
        RateDecision decision = counter.increment(limitPerMinute);
        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        responseHeaders.set("X-RateLimit-Limit", Integer.toString(limitPerMinute));
        responseHeaders.set("X-RateLimit-Remaining", Integer.toString(decision.remaining()));
        responseHeaders.set("X-RateLimit-Reset", Long.toString(decision.resetSeconds()));
        if (!decision.allowed()) {
            responseHeaders.set(HttpHeaders.RETRY_AFTER, Long.toString(decision.resetSeconds()));
            exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    /**
     * 使用远端地址作为限流键，避免在未受信代理场景下直接信任客户端头。
     *
     * @param exchange 当前网关交换对象
     * @return 客户端限流键
     */
    private String resolveClientKey(ServerWebExchange exchange) {
        if (exchange.getRequest().getRemoteAddress() == null) {
            return "unknown";
        }
        return exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
    }

    /**
     * 设置低于内部路径过滤器的执行顺序，确保被拒绝的内部请求不消耗额度。
     *
     * @return 过滤器顺序
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }

    /**
     * 单个客户端的固定窗口计数。
     */
    private static final class WindowCounter {
        private final AtomicLong windowStart = new AtomicLong(System.currentTimeMillis());
        private final AtomicInteger count = new AtomicInteger();

        /**
         * 原子递增当前窗口请求计数。
         *
         * @param limit 每分钟上限
         * @return 限流决策
         */
        private RateDecision increment(int limit) {
            long now = System.currentTimeMillis();
            long start = windowStart.get();
            if (now - start >= WINDOW_MILLIS && windowStart.compareAndSet(start, now)) {
                count.set(0);
            }
            int current = count.incrementAndGet();
            long resetMillis = Math.max(0, WINDOW_MILLIS - (now - windowStart.get()));
            long resetSeconds = Math.max(1, (resetMillis + 999) / 1000);
            return new RateDecision(current <= limit, Math.max(0, limit - current), resetSeconds);
        }
    }

    /**
     * 单次限流决策结果。
     *
     * @param allowed 是否允许
     * @param remaining 剩余额度
     * @param resetSeconds 窗口重置秒数
     */
    private record RateDecision(boolean allowed, int remaining, long resetSeconds) {
    }
}
