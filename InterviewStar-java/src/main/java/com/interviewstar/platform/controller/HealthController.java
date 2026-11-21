package com.interviewstar.platform.controller;

import com.interviewstar.platform.common.response.BaseResponse;
import com.interviewstar.platform.common.response.ResultUtils;
import com.interviewstar.platform.config.PlatformProperties;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HealthController {

    private final PlatformProperties properties;

    @GetMapping({"/health", "/api/v1/system/ping"})
    public BaseResponse<Map<String, String>> health() {
        return ResultUtils.success(Map.of(
                "status", "UP",
                "service", properties.getServiceName()));
    }
}
