package com.interviewstar.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * InterviewStar 平台启动类，负责引导 Spring Boot 应用加载配置、切面代理与配置属性扫描。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableScheduling
@ConfigurationPropertiesScan
@SpringBootApplication
public class InterviewStarApplication {

    /**
     * 应用入口，启动 Spring 容器并加载平台组件。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(InterviewStarApplication.class, args);
    }
}
