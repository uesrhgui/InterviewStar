package com.interviewstar.contracts.common;

/**
 * 内部服务调用请求头常量。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public final class InternalHeaders {

    public static final String TRACE_ID = "X-Trace-Id";
    public static final String CALLER_SERVICE = "X-Caller-Service";
    public static final String INTERNAL_TOKEN = "X-Internal-Token";

    /**
     * 禁止实例化常量类。
     */
    private InternalHeaders() {
    }
}
