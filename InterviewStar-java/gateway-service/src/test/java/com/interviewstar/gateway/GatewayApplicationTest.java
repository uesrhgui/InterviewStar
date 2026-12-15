package com.interviewstar.gateway;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.GlobalCorsProperties;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Gateway 启动与基础路由规则测试，禁用 Nacos 注册以保持测试独立。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.cloud.nacos.discovery.enabled=false",
            "spring.cloud.nacos.discovery.register-enabled=false"
        })
@AutoConfigureWebTestClient
class GatewayApplicationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private GlobalCorsProperties globalCorsProperties;

    @LocalServerPort
    private int port;

    /**
     * 验证新版 Gateway CORS 配置已经从环境成功绑定。
     */
    @Test
    void globalCorsConfigurationIsLoaded() {
        Assertions.assertThat(globalCorsProperties.getCorsConfigurations()).hasSize(1);
        Assertions.assertThat(globalCorsProperties.getCorsConfigurations().values().iterator().next()
                        .getAllowedOrigins())
                .contains("http://localhost:5173");
    }

    /**
     * 验证 Gateway 自有健康接口不依赖后端服务。
     */
    @Test
    void healthEndpointIsAvailable() {
        webTestClient.get()
                .uri("/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.service").isEqualTo("interviewstar-gateway");
    }

    /**
     * 验证内部接口路径不会透过网关暴露。
     */
    @Test
    void internalPathIsBlocked() {
        webTestClient.get()
                .uri("/internal/v1/secret")
                .exchange()
                .expectStatus().isNotFound();
    }

    /**
     * 验证允许来源的 CORS 预检请求可以成功。
     */
    @Test
    void allowedOriginPassesCorsPreflight() {
        webTestClient.options()
                .uri("http://localhost:" + port + "/api/v1/user/login")
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                        "http://localhost:5173");
    }
}
