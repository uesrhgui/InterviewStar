package com.interviewstar.rag.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG 服务配置属性，集中映射服务名、慢请求阈值、Milvus 与索引重建参数。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    private String serviceName = "interviewstar-rag";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Milvus milvus = new Milvus();
    private Rag rag = new Rag();

    /**
     * Milvus 向量库连接配置。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Milvus {
        private String host = "localhost";
        private int port = 19530;
    }

    /**
     * RAG 索引配置，包含异步重建、outbox 调度、有限重试、有界执行器和重排参数。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Rag {
        private boolean autoRebuild = true;
        private boolean workerEnabled = true;
        private String outboxCron = "0/5 * * * * *";
        private int outboxBatchSize = 100;
        private int maxRetries = 5;
        private Duration retryBackoff = Duration.ofSeconds(5);
        private Duration processingTimeout = Duration.ofMinutes(5);
        private int threads = 2;
        private int queueCapacity = 20;
        private Reranker reranker = new Reranker();
    }

    /**
     * Rerank 配置，保留旧策略类型和 DashScope 模型名默认值。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Reranker {
        private String type = "cross-encoder";
        private String crossEncoderModel = "gte-rerank-v2";
    }
}
