package com.interviewstar.platform.common.trace;

import java.util.UUID;
import org.slf4j.MDC;

public final class TraceContext {

    public static final String TRACE_ID_KEY = "traceId";
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TraceContext() {
    }

    public static void set(String traceId) {
        CURRENT.set(traceId);
        MDC.put(TRACE_ID_KEY, traceId);
    }

    public static String current() {
        return CURRENT.get();
    }

    public static String currentOrNew() {
        String traceId = CURRENT.get();
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
            set(traceId);
        }
        return traceId;
    }

    public static void clear() {
        CURRENT.remove();
        MDC.remove(TRACE_ID_KEY);
    }
}
