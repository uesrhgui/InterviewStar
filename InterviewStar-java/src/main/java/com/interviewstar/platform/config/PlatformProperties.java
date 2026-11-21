package com.interviewstar.platform.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    private String serviceName = "interviewstar-server";
    private Duration slowRequestThreshold = Duration.ofSeconds(1);
    private Cors cors = new Cors();
    private Milvus milvus = new Milvus();
    private Jwt jwt = new Jwt();

    @Getter
    @Setter
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    }

    @Getter
    @Setter
    public static class Milvus {
        private String host = "localhost";
        private int port = 19530;
    }

    @Getter
    @Setter
    public static class Jwt {
        private String secret = "interviewstar-dev-secret-change-me";
        private long expiration = 86_400_000L;
    }
}
