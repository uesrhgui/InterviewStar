package com.interviewstar.gateway.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * 网关健康检查接口，为前端和部署探针提供不依赖后端服务的存活状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
public class GatewayHealthController {

    /**
     * 返回网关进程的健康状态和服务名。
     *
     * @return 健康状态响应
     */
    @GetMapping("/health")
    public Mono<Map<String, String>> health() {
        return Mono.just(Map.of(
                "status", "UP",
                "service", "interviewstar-gateway"));
    }
}
