package com.interviewstar.contracts.common;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * Feign 请求头拦截器，向后传播 traceId、调用方服务名与可选的服务级内部凭据。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class FeignTraceRequestInterceptor implements RequestInterceptor {

    private static final Pattern SAFE_TRACE_ID = Pattern.compile("[A-Za-z0-9_-]{8,64}");
    private static final String TRACE_CONTEXT_KEY = "traceId";
    private final String callerService;
    private final String internalToken;

    /**
     * 创建不附带内部凭据的追踪头拦截器。
     *
     * @param callerService 调用方服务名
     */
    public FeignTraceRequestInterceptor(String callerService) {
        this(callerService, "");
    }

    /**
     * 创建追踪头与服务级内部凭据拦截器。
     *
     * @param callerService 调用方服务名
     * @param internalToken 服务间共享凭据，为空时不写入请求头
     */
    public FeignTraceRequestInterceptor(String callerService, String internalToken) {
        this.callerService = callerService;
        this.internalToken = internalToken == null ? "" : internalToken.trim();
    }

    /**
     * 将 traceId、调用方服务名与已配置的内部凭据写入 Feign 请求。
     *
     * @param template Feign 请求模板
     */
    @Override
    public void apply(RequestTemplate template) {
        String traceId = MDC.get(TRACE_CONTEXT_KEY);
        if (traceId == null || !SAFE_TRACE_ID.matcher(traceId).matches()) {
            traceId = UUID.randomUUID().toString();
        }
        template.header(InternalHeaders.TRACE_ID, traceId);
        template.header(InternalHeaders.CALLER_SERVICE, callerService);
        if (!internalToken.isEmpty()) {
            template.header(InternalHeaders.INTERNAL_TOKEN, internalToken);
        }
    }
}
