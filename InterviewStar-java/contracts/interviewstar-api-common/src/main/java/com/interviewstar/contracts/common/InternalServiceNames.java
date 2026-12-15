package com.interviewstar.contracts.common;

/**
 * 内部服务名常量，供 OpenFeign 服务发现和调用关系使用。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public final class InternalServiceNames {

    public static final String IDENTITY = "interviewstar-identity";
    public static final String CONTENT = "interviewstar-content";
    public static final String INTERVIEW = "interviewstar-interview";
    public static final String RAG = "interviewstar-rag";
    public static final String BILLING = "interviewstar-billing";
    public static final String ADMIN = "interviewstar-admin";

    /**
     * 禁止实例化常量类。
     */
    private InternalServiceNames() {
    }
}
