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

    private String serviceName = "interviewstar-server";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Cors cors = new Cors();
    private Milvus milvus = new Milvus();
    private Jwt jwt = new Jwt();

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
}
