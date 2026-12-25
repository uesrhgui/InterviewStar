package com.interviewstar.identity.controller;

import com.interviewstar.identity.config.PlatformProperties;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Identity 服务健康检查接口，为部署探针提供不依赖外部组件的存活状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequiredArgsConstructor
public class IdentityHealthController {

    private final PlatformProperties properties;

    /**
     * 返回服务健康状态和服务名。
     *
     * @return 健康状态响应
     */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "service", properties.getServiceName());
    }
}
