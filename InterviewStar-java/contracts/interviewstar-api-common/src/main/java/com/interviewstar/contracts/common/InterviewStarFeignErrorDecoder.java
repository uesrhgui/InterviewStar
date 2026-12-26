package com.interviewstar.contracts.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Response;
import feign.codec.ErrorDecoder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.slf4j.MDC;

/**
 * Feign 错误解码器，将远端统一错误响应转换为内部服务异常。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class InterviewStarFeignErrorDecoder implements ErrorDecoder {

    private static final int MAX_MESSAGE_LENGTH = 256;
    private final ObjectMapper objectMapper;

    /**
     * 创建 Feign 错误解码器。
     *
     * @param objectMapper JSON 解析器
     */
    public InterviewStarFeignErrorDecoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 解析远端错误响应并返回可传播的业务异常。
     *
     * @param methodKey Feign 方法键
     * @param response 远端响应
     * @return 远端业务异常
     */
    @Override
    public Exception decode(String methodKey, Response response) {
        int fallbackCode = fallbackCode(response.status());
        String fallbackMessage = "远程服务调用失败，HTTP 状态 " + response.status();
        String traceId = MDC.get("traceId");
        int code = fallbackCode;
        String message = fallbackMessage;
        try (InputStream body = response.body() == null ? null : response.body().asInputStream()) {
            if (body != null) {
                JsonNode root = objectMapper.readTree(body);
                code = root.path("code").asInt(fallbackCode);
                message = truncate(root.path("message").asText(fallbackMessage));
                traceId = root.path("traceId").asText(traceId);
            }
        } catch (IOException exception) {
            message = fallbackMessage;
        }
        return new RemoteServiceException(response.status(), code, message, traceId);
    }

    /**
     * 根据 HTTP 状态返回默认业务错误码。
     *
     * @param status HTTP 状态码
     * @return 默认业务错误码
     */
    private int fallbackCode(int status) {
        return switch (status) {
            case 400 -> 40000;
            case 401 -> 40100;
            case 403 -> 40300;
            case 404 -> 40400;
            case 409 -> 40900;
            case 429 -> 42900;
            default -> 50300;
        };
    }

    /**
     * 截断过长错误信息，避免日志和响应无界增长。
     *
     * @param message 原始信息
     * @return 截断后的信息
     */
    private String truncate(String message) {
        if (message == null) {
            return "";
        }
        String safe = message.replaceAll("[\\r\\n]", " ").trim();
        return safe.length() <= MAX_MESSAGE_LENGTH ? safe : safe.substring(0, MAX_MESSAGE_LENGTH);
    }
}
