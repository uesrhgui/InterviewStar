package com.interviewstar.identity;

import com.interviewstar.contracts.admin.AdminAuditClient;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * InterviewStar Identity 服务启动入口，负责认证、用户、会员权益与面试额度。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@EnableFeignClients(clients = AdminAuditClient.class)
@ConfigurationPropertiesScan
@SpringBootApplication
public class IdentityApplication {

    /**
     * 启动 InterviewStar Identity 服务。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(IdentityApplication.class, args);
    }
}
