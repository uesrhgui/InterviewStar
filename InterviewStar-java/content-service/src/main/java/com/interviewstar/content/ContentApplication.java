package com.interviewstar.content;

import com.interviewstar.contracts.admin.AdminAuditClient;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * InterviewStar Content 服务启动入口，负责题库、题目、关系、导入和索引 outbox 生产。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableFeignClients(clients = AdminAuditClient.class)
@ConfigurationPropertiesScan
@SpringBootApplication
public class ContentApplication {

    /**
     * 启动 InterviewStar Content 服务。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(ContentApplication.class, args);
    }
}
