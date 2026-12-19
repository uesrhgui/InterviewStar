package com.interviewstar.interview.security;

import com.interviewstar.interview.common.exception.ErrorCode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * REST 接口访问拒绝处理器，以统一 JSON 结构返回无权限错误。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityErrorWriter errorWriter;

    /**
     * 处理已认证但权限不足的请求。
     *
     * @param request 当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param accessDeniedException 访问拒绝异常
     * @throws IOException 写出响应时发生 I/O 异常
     * @throws ServletException 处理过程中抛出 Servlet 异常
     */
    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException, ServletException {
        errorWriter.write(response, ErrorCode.NO_AUTH_ERROR);
    }
}
