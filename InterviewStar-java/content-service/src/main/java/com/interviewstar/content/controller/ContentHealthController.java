package com.interviewstar.content.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Content 服务存活健康检查接口。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
public class ContentHealthController {

    /**
     * 返回服务存活状态与服务名称。
     *
     * @return 健康状态映射
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "interviewstar-content");
    }
}
