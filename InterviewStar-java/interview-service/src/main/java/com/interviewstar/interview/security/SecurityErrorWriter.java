package com.interviewstar.interview.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.common.response.ResultUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * 安全异常响应写出器，将错误码统一序列化为 JSON 响应。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Component
@RequiredArgsConstructor
public class SecurityErrorWriter {

    private final ObjectMapper objectMapper;

    /**
     * 使用错误码自带的提示信息写出 JSON 响应。
     *
     * @param response 当前 HTTP 响应
     * @param errorCode 错误码，同时决定 HTTP 状态
     * @throws IOException 写出响应时发生 I/O 异常
     */
    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        write(response, errorCode, errorCode.getMessage());
    }

    /**
     * 使用指定提示信息写出 JSON 响应。
     *
     * @param response 当前 HTTP 响应
     * @param errorCode 错误码，同时决定 HTTP 状态
     * @param message 返回给客户端的提示信息
     * @throws IOException 写出响应时发生 I/O 异常
     */
    public void write(HttpServletResponse response, ErrorCode errorCode, String message) throws IOException {
        response.setStatus(errorCode.getHttpStatus().value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), ResultUtils.error(errorCode, message));
    }
}
