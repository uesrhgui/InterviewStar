package com.interviewstar.rag;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * InterviewStar RAG 服务启动入口，负责注册独立检索服务、Mapper 与定时 outbox 消费。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@EnableScheduling
@ConfigurationPropertiesScan
@SpringBootApplication
public class RagApplication {

    /**
     * 启动 InterviewStar RAG 服务。
     *
     * @param args 进程启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(RagApplication.class, args);
    }
}
