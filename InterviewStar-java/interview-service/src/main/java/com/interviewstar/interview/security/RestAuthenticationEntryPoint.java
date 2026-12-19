package com.interviewstar.interview.security;

import com.interviewstar.interview.common.exception.ErrorCode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * REST 接口未认证入口，以统一 JSON 结构返回未登录错误。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityErrorWriter errorWriter;

    /**
     * 处理未认证访问受保护资源的请求。
     *
     * @param request 当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param authException 认证异常
     * @throws IOException 写出响应时发生 I/O 异常
     * @throws ServletException 处理过程中抛出 Servlet 异常
     */
    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException, ServletException {
        errorWriter.write(response, ErrorCode.NOT_LOGIN_ERROR);
    }
}
