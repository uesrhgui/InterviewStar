package com.interviewstar.identity.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Identity 内部服务凭据过滤器单元测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InternalServiceAuthFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 验证未配置凭据时保持向后兼容放行。
     *
     * @throws Exception 过滤异常时抛出
     */
    @Test
    void emptyTokenAllowsInternalRequest() throws Exception {
        InternalServiceAuthFilter filter = new InternalServiceAuthFilter(objectMapper, "");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/v1/identity/users/1/access-context");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
    }

    /**
     * 验证启用凭据后缺失或错误凭据返回 403/40300，正确凭据和非内部路径正常放行。
     *
     * @throws Exception 过滤异常时抛出
     */
    @Test
    void configuredTokenEnforcesHeaderOnInternalPathsOnly() throws Exception {
        InternalServiceAuthFilter filter = new InternalServiceAuthFilter(objectMapper, "secret-123");

        // 缺失凭据
        MockHttpServletRequest missingReq = new MockHttpServletRequest("POST", "/internal/v1/identity/users/1/membership/renewals");
        MockHttpServletResponse missingRes = new MockHttpServletResponse();
        MockFilterChain missingChain = new MockFilterChain();
        filter.doFilter(missingReq, missingRes, missingChain);
        assertThat(missingRes.getStatus()).isEqualTo(403);
        assertThat(missingRes.getContentAsString()).contains("40300");
        assertThat(missingChain.getRequest()).isNull();

        // 错误凭据
        MockHttpServletRequest wrongReq = new MockHttpServletRequest("GET", "/internal/v1/identity/users/1/access-context");
        wrongReq.addHeader("X-Internal-Token", "wrong");
        MockHttpServletResponse wrongRes = new MockHttpServletResponse();
        MockFilterChain wrongChain = new MockFilterChain();
        filter.doFilter(wrongReq, wrongRes, wrongChain);
        assertThat(wrongRes.getStatus()).isEqualTo(403);
        assertThat(wrongChain.getRequest()).isNull();

        // 正确凭据
        MockHttpServletRequest okReq = new MockHttpServletRequest("GET", "/internal/v1/identity/users/1/access-context");
        okReq.addHeader("X-Internal-Token", "secret-123");
        MockHttpServletResponse okRes = new MockHttpServletResponse();
        MockFilterChain okChain = new MockFilterChain();
        filter.doFilter(okReq, okRes, okChain);
        assertThat(okRes.getStatus()).isEqualTo(200);
        assertThat(okChain.getRequest()).isNotNull();

        // 非内部路径不受影响
        MockHttpServletRequest publicReq = new MockHttpServletRequest("GET", "/health");
        MockHttpServletResponse publicRes = new MockHttpServletResponse();
        MockFilterChain publicChain = new MockFilterChain();
        filter.doFilter(publicReq, publicRes, publicChain);
        assertThat(publicRes.getStatus()).isEqualTo(200);
        assertThat(publicChain.getRequest()).isNotNull();
    }
}
