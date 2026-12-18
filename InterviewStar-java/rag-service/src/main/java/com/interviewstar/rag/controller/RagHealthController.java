package com.interviewstar.rag.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RAG 服务健康检查接口，为部署探针提供不依赖外部检索组件的存活状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
public class RagHealthController {

    /**
     * 返回服务健康状态和服务名。
     *
     * @return 健康状态响应
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "service", "interviewstar-rag");
    }
}
