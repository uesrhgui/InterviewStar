package com.interviewstar.rag.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * RAG 服务业务错误码，与核心服务保持统一响应码和 HTTP 状态语义。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
public enum ErrorCode {

    SUCCESS(0, "ok", HttpStatus.OK),
    PARAMS_ERROR(40000, "请求参数错误", HttpStatus.BAD_REQUEST),
    FORBIDDEN_ERROR(40300, "禁止访问", HttpStatus.FORBIDDEN),
    NOT_FOUND_ERROR(40400, "请求数据不存在", HttpStatus.NOT_FOUND),
    SYSTEM_ERROR(50000, "系统内部异常", HttpStatus.INTERNAL_SERVER_ERROR),
    OPERATION_ERROR(50001, "操作失败", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    /**
     * 初始化错误码及其默认消息与 HTTP 状态。
     *
     * @param code 业务错误码
     * @param message 默认提示信息
     * @param httpStatus 对应的 HTTP 状态
     */
    ErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
