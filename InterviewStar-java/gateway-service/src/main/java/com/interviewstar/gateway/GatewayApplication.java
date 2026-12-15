package com.interviewstar.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * InterviewStar 网关启动入口，负责统一 API 路由、跨域配置和服务注册。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootApplication
public class GatewayApplication {

    /**
     * 启动 InterviewStar Gateway。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
