package com.interviewstar.identity.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.Serializable;
import lombok.Getter;

/**
 * Identity 服务统一响应体，封装业务码、提示信息、响应数据和链路追踪号。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BaseResponse<T> implements Serializable {

    private final int code;
    private final String message;
    private final T data;
    private final String traceId;

    /**
     * 构造统一响应体。
     *
     * @param code 业务响应码
     * @param message 提示信息
     * @param data 响应数据
     * @param traceId 链路追踪号
     */
    public BaseResponse(int code, String message, T data, String traceId) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = traceId;
    }
}
