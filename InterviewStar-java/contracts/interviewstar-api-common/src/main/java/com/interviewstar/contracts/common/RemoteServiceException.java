package com.interviewstar.contracts.common;

/**
 * 远程服务调用失败异常，保留 HTTP 状态、远端业务码和追踪号。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class RemoteServiceException extends RuntimeException {

    private final int httpStatus;
    private final int code;
    private final String traceId;

    /**
     * 创建远程服务调用异常。
     *
     * @param httpStatus HTTP 状态码
     * @param code 远端业务错误码
     * @param message 中文错误说明
     * @param traceId 远端追踪号
     */
    public RemoteServiceException(int httpStatus, int code, String message, String traceId) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.traceId = traceId;
    }

    /**
     * 返回远端 HTTP 状态码。
     *
     * @return HTTP 状态码
     */
    public int getHttpStatus() {
        return httpStatus;
    }

    /**
     * 返回远端业务错误码。
     *
     * @return 业务错误码
     */
    public int getCode() {
        return code;
    }

    /**
     * 返回远端追踪号。
     *
     * @return 追踪号
     */
    public String getTraceId() {
        return traceId;
    }
}
