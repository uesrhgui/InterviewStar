package com.interviewstar.content.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Content 服务配置属性，集中映射 platform 前缀下的服务名、CORS、JWT 与导入任务配置。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    private String serviceName = "interviewstar-content";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Cors cors = new Cors();
    private Jwt jwt = new Jwt();
    private Import importTask = new Import();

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
     * JWT 校验配置，包含签名密钥与有效期。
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
}
