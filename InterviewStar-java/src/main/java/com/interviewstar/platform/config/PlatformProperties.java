package com.interviewstar.platform.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 平台配置属性，集中映射 platform 前缀下的服务名、慢请求阈值、跨域、Milvus 与 JWT 配置。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    private String serviceName = "interviewstar-core";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Cors cors = new Cors();
    private Milvus milvus = new Milvus();
    private Jwt jwt = new Jwt();
    private Import importTask = new Import();
    private Rag rag = new Rag();
    private Interview interview = new Interview();
    private Membership membership = new Membership();

    /**
     * 跨域配置，定义允许访问的来源列表。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    }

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
     * JWT 签发配置，包含密钥与有效期。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Jwt {
        private String secret = "";
        private long expiration = 86_400_000L;
    }

    /**
     * 文件导入配置，包含受控存储目录、上传配额、保留期和有界执行器参数。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Import {
        private String storageDir = "./data/uploads";
        private long maxFileSize = 32L * 1024 * 1024;
        private int maxPdfPages = 200;
        private int maxDailyImports = 10;
        private int threads = 2;
        private int queueCapacity = 20;
        private Duration retention = Duration.ofDays(180);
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

    /**
     * AI 面试配置，包含有界执行器、重连窗口、安全 URL 限制和数据保留期。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Interview {
        private boolean recoveryEnabled = true;
        private boolean retentionEnabled = true;
        private int threads = 2;
        private int queueCapacity = 20;
        private Duration reconnectTimeout = Duration.ofMinutes(10);
        private int maxRedirects = 3;
        private int maxResponseBytes = 1024 * 1024;
        private Duration retention = Duration.ofDays(180);
        private String modelName = "qwen-plus";
        private String promptVersion = "interview-v1";
    }

    /**
     * 会员配置，包含模拟支付开关、新注册赠送、月度套餐快照和不同角色的面试月额度。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Membership {
        private boolean mockPaymentEnabled = true;
        private String planCode = "monthly";
        private String planName = "面试会员";
        private int priceFen = 1990;
        private int durationDays = 30;
        private int registrationGiftDays = 30;
        private int freeMonthlyInterviews = 1;
        private int memberMonthlyInterviews = 3;
    }
}
