package com.interviewstar.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 内部接口隔离过滤器，阻止外部请求通过 Gateway 访问 `/internal/**` 路径。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
public class InternalPathBlockFilter implements org.springframework.cloud.gateway.filter.GlobalFilter, Ordered {

    private static final String INTERNAL_PATH_PREFIX = "/internal";

    /**
     * 检查请求路径，命中内部接口前缀时直接返回 404，否则继续执行过滤链。
     *
     * @param exchange 当前网关交换对象
     * @param chain 后续过滤链
     * @return 过滤处理结果
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange,
            org.springframework.cloud.gateway.filter.GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (path.equals(INTERNAL_PATH_PREFIX) || path.startsWith(INTERNAL_PATH_PREFIX + "/")) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    /**
     * 设置高优先级，确保内部路径在后端路由执行前被拒绝。
     *
     * @return 过滤器顺序
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 2;
    }
}
