package com.interviewstar.platform.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 异步执行器配置，以有界线程和队列隔离索引重建与普通业务、文件导入任务。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class RagExecutorConfig {

    /**
     * 创建有界 RAG 执行器，队列满时快速拒绝并由重建服务记录明确降级。
     *
     * @param properties 平台配置
     * @return RAG 执行器
     */
    @Bean(name = "ragExecutor", destroyMethod = "shutdown")
    public ExecutorService ragExecutor(PlatformProperties properties) {
        int threads = properties.getRag().getThreads();
        int queueCapacity = properties.getRag().getQueueCapacity();
        return new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCapacity), new ThreadPoolExecutor.AbortPolicy());
    }
}
