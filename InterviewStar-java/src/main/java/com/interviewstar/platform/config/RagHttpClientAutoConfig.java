package com.interviewstar.platform.config;

import java.time.Duration;
import org.eclipse.jetty.client.HttpClient;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.client.JettyClientHttpRequestFactory;

/**
 * DashScope 同步 HTTP 客户端配置，复制旧项目 Jetty 方案并将默认超时调整为 120 秒。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Configuration
public class RagHttpClientAutoConfig {

    private static final long TIMEOUT_SECONDS =
            Long.parseLong(System.getenv().getOrDefault("DASHSCOPE_READ_TIMEOUT", "120"));

    /**
     * 创建并启动 Jetty 客户端，连接超时 30 秒，空闲超时由配置决定。
     *
     * @return Jetty HTTP 客户端
     * @throws Exception 启动失败时抛出
     */
    @Bean(destroyMethod = "stop")
    public HttpClient dashScopeJettyHttpClient() throws Exception {
        HttpClient client = new HttpClient();
        client.setIdleTimeout(TIMEOUT_SECONDS * 1000L);
        client.setConnectTimeout(30_000L);
        client.start();
        return client;
    }

    /**
     * 最后应用 RestClient 定制器，覆盖框架默认的 10 秒请求工厂超时。
     *
     * @param dashScopeJettyHttpClient Jetty 客户端
     * @return RestClient 定制器
     */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    public RestClientCustomizer dashScopeLargeTimeoutRestClientCustomizer(HttpClient dashScopeJettyHttpClient) {
        JettyClientHttpRequestFactory factory = new JettyClientHttpRequestFactory(dashScopeJettyHttpClient);
        factory.setReadTimeout(Duration.ofSeconds(TIMEOUT_SECONDS));
        return builder -> builder.requestFactory(factory);
    }
}
