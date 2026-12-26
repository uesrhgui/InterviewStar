package com.interviewstar.interview.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 内部接口服务级凭据过滤器，配置 platform.internal.token 后使用常量时间校验 X-Internal-Token。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    private static final String INTERNAL_PREFIX = "/internal/";
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

    private final ObjectMapper objectMapper;
    private final String expectedToken;

    /**
     * 创建内部接口鉴权过滤器。
     *
     * @param objectMapper JSON 序列化器
     * @param expectedToken 配置的服务间共享凭据，留空时保持放行
     */
    public InternalServiceAuthFilter(
            ObjectMapper objectMapper,
            @Value("${platform.internal.token:}") String expectedToken) {
        this.objectMapper = objectMapper;
        this.expectedToken = expectedToken == null ? "" : expectedToken.trim();
    }

    /**
     * 仅对 /internal/ 前缀请求校验服务级共享凭据。
     *
     * @param request 当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param filterChain 过滤器链
     * @throws ServletException Servlet 异常
     * @throws IOException 输入输出异常
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith(INTERNAL_PREFIX) || expectedToken.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }
        String provided = request.getHeader(INTERNAL_TOKEN_HEADER);
        if (provided == null || !MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                provided.trim().getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            BaseResponse<Void> body = ResultUtils.error(ErrorCode.FORBIDDEN_ERROR, "内部服务凭据无效");
            response.getWriter().write(objectMapper.writeValueAsString(body));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
