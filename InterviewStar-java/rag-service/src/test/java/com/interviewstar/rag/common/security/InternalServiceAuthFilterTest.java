package com.interviewstar.rag.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * RAG 内部服务凭据过滤器单元测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InternalServiceAuthFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 验证启用凭据后缺失/错误凭据被拒绝并返回 40300，正确凭据放行。
     *
     * @throws Exception 过滤异常时抛出
     */
    @Test
    void enforcesInternalTokenOnRagInternalEndpoint() throws Exception {
        InternalServiceAuthFilter filter = new InternalServiceAuthFilter(objectMapper, "rag-secret");

        MockHttpServletRequest missingReq = new MockHttpServletRequest("POST", "/internal/v1/rag/retrieval");
        MockHttpServletResponse missingRes = new MockHttpServletResponse();
        MockFilterChain missingChain = new MockFilterChain();
        filter.doFilter(missingReq, missingRes, missingChain);
        assertThat(missingRes.getStatus()).isEqualTo(403);
        assertThat(missingRes.getContentAsString()).contains("40300");
        assertThat(missingChain.getRequest()).isNull();

        MockHttpServletRequest okReq = new MockHttpServletRequest("POST", "/internal/v1/rag/retrieval");
        okReq.addHeader("X-Internal-Token", "rag-secret");
        MockHttpServletResponse okRes = new MockHttpServletResponse();
        MockFilterChain okChain = new MockFilterChain();
        filter.doFilter(okReq, okRes, okChain);
        assertThat(okRes.getStatus()).isEqualTo(200);
        assertThat(okChain.getRequest()).isNotNull();
    }
}
