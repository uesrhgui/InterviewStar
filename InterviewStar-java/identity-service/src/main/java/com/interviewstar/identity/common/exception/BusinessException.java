package com.interviewstar.identity.common.exception;

import lombok.Getter;

/**
 * Identity 服务业务异常，携带业务错误码与提示信息供全局异常处理器统一转换。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
public class BusinessException extends RuntimeException {

    private final int code;

    /**
     * 使用错误码与消息构造业务异常。
     *
     * @param code 业务错误码
     * @param message 异常提示信息
     */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 使用预定义错误码与默认消息构造业务异常。
     *
     * @param errorCode 预定义错误码
     */
    public BusinessException(ErrorCode errorCode) {
        this(errorCode.getCode(), errorCode.getMessage());
    }

    /**
     * 使用预定义错误码与自定义消息构造业务异常。
     *
     * @param errorCode 预定义错误码
     * @param message 自定义异常提示信息
     */
    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode.getCode(), message);
    }
}
