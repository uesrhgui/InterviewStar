package com.interviewstar.interview.common.trace;

import java.util.UUID;
import org.slf4j.MDC;

/**
 * 链路追踪上下文，基于 ThreadLocal 与 MDC 保存并传递当前请求的追踪号。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public final class TraceContext {

    public static final String TRACE_ID_KEY = "traceId";
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    /**
     * 私有构造器，禁止实例化工具类。
     */
    private TraceContext() {
    }

    /**
     * 设置当前线程的追踪号，并同步写入日志 MDC。
     *
     * @param traceId 追踪号
     */
    public static void set(String traceId) {
        CURRENT.set(traceId);
        MDC.put(TRACE_ID_KEY, traceId);
    }

    /**
     * 获取当前线程绑定的追踪号。
     *
     * @return 当前追踪号，未设置时为 null
     */
    public static String current() {
        return CURRENT.get();
    }

    /**
     * 获取当前追踪号，不存在时生成新的 UUID 追踪号并绑定到当前线程。
     *
     * @return 当前或新生成的追踪号
     */
    public static String currentOrNew() {
        String traceId = CURRENT.get();
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
            set(traceId);
        }
        return traceId;
    }

    /**
     * 清除当前线程的追踪号与 MDC 记录，避免线程复用时串号。
     */
    public static void clear() {
        CURRENT.remove();
        MDC.remove(TRACE_ID_KEY);
    }
}
