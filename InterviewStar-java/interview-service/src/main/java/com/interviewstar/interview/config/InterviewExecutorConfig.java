package com.interviewstar.interview.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 面试异步执行器配置，使用有界线程和队列隔离阻塞回答与 WebSocket 接收线程。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class InterviewExecutorConfig {

    /**
     * 创建面试专用有界执行器，队列满时快速拒绝并返回可理解的忙状态。
     *
     * @param properties 平台配置
     * @return 面试执行器
     */
    @Bean(name = "interviewExecutor", destroyMethod = "shutdown")
    public ExecutorService interviewExecutor(PlatformProperties properties) {
        int threads = properties.getInterview().getThreads();
        int queueCapacity = properties.getInterview().getQueueCapacity();
        return new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCapacity), new ThreadPoolExecutor.AbortPolicy());
    }
}
