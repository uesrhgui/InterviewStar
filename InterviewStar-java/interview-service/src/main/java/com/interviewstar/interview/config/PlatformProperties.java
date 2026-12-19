package com.interviewstar.interview.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Interview 服务配置属性，集中映射服务名、跨域、JWT、面试运行时与会员面试额度配置。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    private String serviceName = "interviewstar-interview";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Cors cors = new Cors();
    private Jwt jwt = new Jwt();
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
     * JWT 校验配置，必须与 core 服务保持相同密钥。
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
     * AI 面试配置，包含恢复开关、保留任务开关、有界执行器、重连窗口和安全 URL 限制。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Interview {
        private boolean recoveryEnabled = true;
        private boolean retentionEnabled = true;
        private String retentionCron = "0 30 3 * * *";
        private boolean websocketContainerEnabled = true;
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
     * 会员面试额度配置，保持普通用户每月 1 次、有效会员每月 3 次的既有业务规则。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Getter
    @Setter
    public static class Membership {
        private int freeMonthlyInterviews = 1;
        private int memberMonthlyInterviews = 3;
    }
}
