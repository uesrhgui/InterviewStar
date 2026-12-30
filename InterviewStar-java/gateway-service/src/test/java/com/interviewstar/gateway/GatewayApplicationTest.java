package com.interviewstar.gateway;

import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.GlobalCorsProperties;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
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

    @Autowired
    private List<RouteDefinitionLocator> routeDefinitionLocators;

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

    /**
     * 验证管理员接口优先路由到 Admin Service，其余 API 继续路由到 core。
     */
    @Test
    void adminRouteTargetsAdminServiceBeforeCore() {
        List<RouteDefinition> definitions = routeDefinitionLocators.stream()
                .flatMap(locator -> locator.getRouteDefinitions().collectList().block().stream())
                .toList();
        RouteDefinition admin = definitions.stream()
                .filter(route -> "interviewstar-admin-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();
        RouteDefinition core = definitions.stream()
                .filter(route -> "interviewstar-core-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();

        Assertions.assertThat(admin.getUri().toString()).isEqualTo("lb://interviewstar-admin");
        Assertions.assertThat(admin.getOrder()).isEqualTo(-10);
        Assertions.assertThat(admin.getPredicates()).anySatisfy(predicate -> {
            Assertions.assertThat(predicate.getName()).isEqualTo("Path");
            Assertions.assertThat(predicate.getArgs()).containsValue("/api/v1/admin/**");
        });
        Assertions.assertThat(core.getUri().toString()).isEqualTo("lb://interviewstar-core");
        Assertions.assertThat(core.getOrder()).isZero();
    }

    /**
     * 验证面试、薄弱点和 WebSocket 路由优先命中 Interview Service，避免被 core 通配路由抢先。
     */
    @Test
    void interviewRoutesTargetInterviewServiceBeforeCore() {
        List<RouteDefinition> definitions = routeDefinitionLocators.stream()
                .flatMap(locator -> locator.getRouteDefinitions().collectList().block().stream())
                .toList();
        RouteDefinition core = definitions.stream()
                .filter(route -> "interviewstar-core-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();
        RouteDefinition coreWebsocket = definitions.stream()
                .filter(route -> "interviewstar-core-websocket".equals(route.getId()))
                .findFirst()
                .orElseThrow();

        assertRouteContainsPath(definitions, "interviewstar-interview-api",
                "lb://interviewstar-interview", "/api/v1/interviews/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-interview-weak-points",
                "lb://interviewstar-interview", "/api/v1/users/me/weak-points", -20);
        assertRouteContainsPath(definitions, "interviewstar-interview-websocket",
                "lb://interviewstar-interview", "/ws/interview", -20);
        Assertions.assertThat(core.getUri().toString()).isEqualTo("lb://interviewstar-core");
        Assertions.assertThat(core.getOrder()).isZero();
        Assertions.assertThat(coreWebsocket.getUri().toString()).isEqualTo("lb://interviewstar-core");
        Assertions.assertThat(coreWebsocket.getOrder()).isZero();
    }

    /**
     * 验证会员订单与模拟支付路由指向 Billing Service，且不包含会员状态查询路径。
     */
    @Test
    void billingRoutesTargetBillingServiceAndExcludeMembershipMe() {
        List<RouteDefinition> definitions = routeDefinitionLocators.stream()
                .flatMap(locator -> locator.getRouteDefinitions().collectList().block().stream())
                .toList();
        RouteDefinition core = definitions.stream()
                .filter(route -> "interviewstar-core-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();

        assertRouteContainsPath(definitions, "interviewstar-billing-orders",
                "lb://interviewstar-billing", "/api/v1/membership/orders", -20);
        assertRouteContainsPath(definitions, "interviewstar-billing-mock-pay",
                "lb://interviewstar-billing", "/api/v1/membership/orders/*/mock-pay", -20);
        Assertions.assertThat(core.getUri().toString()).isEqualTo("lb://interviewstar-core");
        Assertions.assertThat(core.getOrder()).isZero();

        List<String> billingPaths = definitions.stream()
                .filter(route -> route.getId().startsWith("interviewstar-billing-"))
                .flatMap(route -> route.getPredicates().stream()
                        .filter(predicate -> "Path".equals(predicate.getName()))
                        .flatMap(predicate -> predicate.getArgs().values().stream()))
                .distinct()
                .toList();
        Assertions.assertThat(billingPaths).containsExactlyInAnyOrder(
                "/api/v1/membership/orders",
                "/api/v1/membership/orders/*/mock-pay");
        Assertions.assertThat(billingPaths).doesNotContain("/api/v1/membership/me");
    }

    /**
     * 验证用户与会员状态接口优先路由到 Identity Service，且不抢占会员订单路由。
     */
    @Test
    void identityRoutesTargetIdentityServiceBeforeCore() {
        List<RouteDefinition> definitions = routeDefinitionLocators.stream()
                .flatMap(locator -> locator.getRouteDefinitions().collectList().block().stream())
                .toList();
        RouteDefinition core = definitions.stream()
                .filter(route -> "interviewstar-core-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();

        assertRouteContainsPath(definitions, "interviewstar-identity-users",
                "lb://interviewstar-identity", "/api/v1/user/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-identity-membership",
                "lb://interviewstar-identity", "/api/v1/membership/me", -20);
        Assertions.assertThat(core.getUri().toString()).isEqualTo("lb://interviewstar-core");
        Assertions.assertThat(core.getOrder()).isZero();

        List<String> identityPaths = definitions.stream()
                .filter(route -> route.getId().startsWith("interviewstar-identity-"))
                .flatMap(route -> route.getPredicates().stream()
                        .filter(predicate -> "Path".equals(predicate.getName()))
                        .flatMap(predicate -> predicate.getArgs().values().stream()))
                .distinct()
                .toList();
        Assertions.assertThat(identityPaths).containsExactlyInAnyOrder(
                "/api/v1/user/**",
                "/api/v1/membership/me");
        Assertions.assertThat(identityPaths).doesNotContain(
                "/api/v1/membership/orders",
                "/api/v1/membership/orders/*/mock-pay");
    }

    /**
     * 验证题库、题目、刷题练习、导入和官方题库加题路由优先命中 Content Service，高于 Admin 和 core。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Test
    void contentRoutesTargetContentServiceBeforeAdminAndCore() {
        List<RouteDefinition> definitions = routeDefinitionLocators.stream()
                .flatMap(locator -> locator.getRouteDefinitions().collectList().block().stream())
                .toList();
        RouteDefinition admin = definitions.stream()
                .filter(route -> "interviewstar-admin-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();
        RouteDefinition core = definitions.stream()
                .filter(route -> "interviewstar-core-api".equals(route.getId()))
                .findFirst()
                .orElseThrow();

        assertRouteContainsPath(definitions, "interviewstar-content-rest",
                "lb://interviewstar-content", "/api/v1/question-banks/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-rest",
                "lb://interviewstar-content", "/api/v1/questions/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-rest",
                "lb://interviewstar-content", "/api/v1/imports/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-rest",
                "lb://interviewstar-content", "/api/v1/practice/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-legacy",
                "lb://interviewstar-content", "/api/v1/questionBank/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-legacy",
                "lb://interviewstar-content", "/api/v1/question/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-legacy",
                "lb://interviewstar-content", "/api/v1/questionBankQuestion/**", -20);
        assertRouteContainsPath(definitions, "interviewstar-content-admin-banks",
                "lb://interviewstar-content", "/api/v1/admin/question-banks/**", -20);
        Assertions.assertThat(admin.getOrder()).isEqualTo(-10);
        Assertions.assertThat(core.getOrder()).isZero();
    }

    /**
     * 断言路由指向指定服务并包含指定路径和优先级。
     *
     * @param definitions 全部路由定义
     * @param routeId 路由 ID
     * @param expectedUri 期望路由 URI
     * @param path 需要断言的 Path 模式
     * @param order 期望优先级
     */
    private void assertRouteContainsPath(List<RouteDefinition> definitions, String routeId,
                                         String expectedUri, String path, int order) {
        RouteDefinition route = definitions.stream()
                .filter(candidate -> routeId.equals(candidate.getId()))
                .findFirst()
                .orElseThrow();
        Assertions.assertThat(route.getUri().toString()).isEqualTo(expectedUri);
        Assertions.assertThat(route.getOrder()).isEqualTo(order);
        Assertions.assertThat(route.getPredicates()).anySatisfy(predicate -> {
            Assertions.assertThat(predicate.getName()).isEqualTo("Path");
            Assertions.assertThat(predicate.getArgs()).containsValue(path);
        });
    }
}
