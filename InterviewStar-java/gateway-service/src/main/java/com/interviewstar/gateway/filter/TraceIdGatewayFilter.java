package com.interviewstar.gateway.filter;

import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 追踪号网关过滤器，复用合法请求头或生成新追踪号，并同时写入请求和响应头。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class TraceIdGatewayFilter implements GlobalFilter, Ordered {

    public static final String TRACE_HEADER = "X-Trace-Id";
    private static final Pattern SAFE_TRACE_ID = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    /**
     * 解析追踪号，写回响应头并向后端服务透传。
     *
     * @param exchange 当前网关交换对象
     * @param chain 后续过滤链
     * @return 过滤处理结果
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String traceId = resolveTraceId(exchange.getRequest().getHeaders().getFirst(TRACE_HEADER));
        exchange.getResponse().getHeaders().set(TRACE_HEADER, traceId);
        ServerHttpRequest tracedRequest = exchange.getRequest().mutate()
                .headers(headers -> headers.set(TRACE_HEADER, traceId))
                .build();
        return chain.filter(exchange.mutate().request(tracedRequest).build());
    }

    /**
     * 校验候选追踪号格式，不合法时生成 UUID。
     *
     * @param candidate 请求头中的候选追踪号
     * @return 可安全透传的追踪号
     */
    private String resolveTraceId(String candidate) {
        if (candidate != null && SAFE_TRACE_ID.matcher(candidate).matches()) {
            return candidate;
        }
        return UUID.randomUUID().toString();
    }

    /**
     * 设置最高优先级，确保后续过滤器和后端请求都能获得追踪号。
     *
     * @return 过滤器顺序
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
