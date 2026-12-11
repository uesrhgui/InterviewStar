package com.interviewstar.platform.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import com.interviewstar.platform.metrics.PlatformMetrics;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 文件导入异步执行器配置，使用有界线程和队列限制模型解析并发。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class ImportExecutorConfig {

    /**
     * 创建有界导入执行器，队列满时快速拒绝，由任务服务返回可理解的忙状态。
     *
     * @param properties 平台配置
     * @param metrics 指标组件
     * @return 导入执行器
     */
    @Bean(name = "importExecutor", destroyMethod = "shutdown")
    public ExecutorService importExecutor(PlatformProperties properties, PlatformMetrics metrics) {
        int threads = properties.getImportTask().getThreads();
        int queueCapacity = properties.getImportTask().getQueueCapacity();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCapacity), new ThreadPoolExecutor.AbortPolicy());
        metrics.bindImportExecutor(executor);
        return executor;
    }
}
