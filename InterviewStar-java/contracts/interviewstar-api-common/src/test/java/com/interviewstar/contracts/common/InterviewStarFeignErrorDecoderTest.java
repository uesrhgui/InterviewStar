package com.interviewstar.contracts.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feign 错误解码器测试。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class InterviewStarFeignErrorDecoderTest {

    /**
     * 验证远端统一错误码和追踪号会被保留。
     */
    @Test
    void decodesRemoteBusinessError() {
        Request request = Request.create(
                Request.HttpMethod.GET,
                "http://interviewstar-content/internal/v1/content/questions/batch",
                Map.of(),
                null,
                StandardCharsets.UTF_8,
                null);
        Response response = Response.builder()
                .status(403)
                .reason("Forbidden")
                .request(request)
                .headers(Map.of())
                .body("{\"code\":40301,\"message\":\"会员内容未解锁\",\"traceId\":\"remote-trace-1\"}",
                        StandardCharsets.UTF_8)
                .build();
        InterviewStarFeignErrorDecoder decoder =
                new InterviewStarFeignErrorDecoder(new ObjectMapper());

        Exception exception = decoder.decode("ContentQuestionClient#batchQuery", response);

        assertThat(exception).isInstanceOf(RemoteServiceException.class);
        RemoteServiceException remote = (RemoteServiceException) exception;
        assertThat(remote.getHttpStatus()).isEqualTo(403);
        assertThat(remote.getCode()).isEqualTo(40301);
        assertThat(remote.getMessage()).isEqualTo("会员内容未解锁");
        assertThat(remote.getTraceId()).isEqualTo("remote-trace-1");
    }

    /**
     * 验证 409 响应在缺少业务码体时会映射为默认幂等冲突码 40900。
     */
    @Test
    void decodesConflictStatusToDefaultIdempotencyCode() {
        Request request = Request.create(
                Request.HttpMethod.POST,
                "http://interviewstar-identity/internal/v1/identity/users/1/membership/renewals",
                Map.of(),
                null,
                StandardCharsets.UTF_8,
                null);
        Response response = Response.builder()
                .status(409)
                .reason("Conflict")
                .request(request)
                .headers(Map.of())
                .build();
        InterviewStarFeignErrorDecoder decoder =
                new InterviewStarFeignErrorDecoder(new ObjectMapper());

        Exception exception = decoder.decode("IdentityAccessClient#renewMembership", response);

        assertThat(exception).isInstanceOf(RemoteServiceException.class);
        RemoteServiceException remote = (RemoteServiceException) exception;
        assertThat(remote.getHttpStatus()).isEqualTo(409);
        assertThat(remote.getCode()).isEqualTo(40900);
    }
}
