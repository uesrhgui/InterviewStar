package com.interviewstar.platform.controller;

import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.config.PlatformProperties;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查接口，供负载均衡与部署探针确认服务存活状态。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@RestController
@RequiredArgsConstructor
public class HealthController {

    private final PlatformProperties properties;

    /**
     * 返回服务运行状态与服务名，用于健康检查与连通性探测。
     *
     * @return 包含 status 与 service 字段的响应体
     */
    @GetMapping({"/health", "/api/v1/system/ping"})
    public BaseResponse<Map<String, String>> health() {
        return ResultUtils.success(Map.of(
                "status", "UP",
                "service", properties.getServiceName()));
    }
}
