package com.interviewstar.admin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * InterviewStar Admin 服务启动入口，负责系统总览聚合与管理员操作日志。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@ConfigurationPropertiesScan
@SpringBootApplication
public class AdminApplication {

    /**
     * 启动 InterviewStar Admin 服务。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(AdminApplication.class, args);
    }
}
