package com.interviewstar.identity.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Identity 服务业务错误码，与平台统一响应码和 HTTP 状态语义保持一致。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Getter
public enum ErrorCode {

    SUCCESS(0, "ok", HttpStatus.OK),
    PARAMS_ERROR(40000, "请求参数错误", HttpStatus.BAD_REQUEST),
    NOT_LOGIN_ERROR(40100, "未登录", HttpStatus.UNAUTHORIZED),
    NO_AUTH_ERROR(40101, "无权限", HttpStatus.FORBIDDEN),
    FORBIDDEN_ERROR(40300, "禁止访问", HttpStatus.FORBIDDEN),
    MEMBERSHIP_REQUIRED(40301, "该内容为会员专享，请先开通会员", HttpStatus.FORBIDDEN),
    NOT_FOUND_ERROR(40400, "请求数据不存在", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED_ERROR(40500, "请求方法不支持", HttpStatus.METHOD_NOT_ALLOWED),
    IDEMPOTENCY_CONFLICT(40900, "幂等键已对应其他请求", HttpStatus.CONFLICT),
    TOO_MANY_REQUESTS_ERROR(42900, "请求过于频繁", HttpStatus.TOO_MANY_REQUESTS),
    INTERVIEW_QUOTA_EXCEEDED(42901, "本月 AI 面试次数已用完", HttpStatus.TOO_MANY_REQUESTS),
    SYSTEM_ERROR(50000, "系统内部异常", HttpStatus.INTERNAL_SERVER_ERROR),
    OPERATION_ERROR(50001, "操作失败", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    /**
     * 初始化错误码及其默认提示与 HTTP 状态。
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
