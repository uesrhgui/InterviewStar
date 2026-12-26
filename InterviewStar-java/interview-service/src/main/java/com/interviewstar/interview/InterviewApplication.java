package com.interviewstar.interview;

import com.interviewstar.contracts.identity.IdentityAccessClient;
import com.interviewstar.contracts.rag.RagQuestionClient;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * InterviewStar Interview 服务启动入口，负责面试编排、WebSocket、报告和数据保留任务。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@EnableScheduling
@EnableFeignClients(clients = {RagQuestionClient.class, IdentityAccessClient.class})
@ConfigurationPropertiesScan
@SpringBootApplication
public class InterviewApplication {

    /**
     * 启动 InterviewStar Interview 服务。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(InterviewApplication.class, args);
    }
}
