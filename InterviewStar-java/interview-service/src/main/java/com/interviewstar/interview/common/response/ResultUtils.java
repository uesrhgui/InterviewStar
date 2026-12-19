package com.interviewstar.interview.common.response;

import com.interviewstar.interview.common.exception.ErrorCode;
import com.interviewstar.interview.common.trace.TraceContext;

/**
 * 统一响应体构建工具，按成功或错误场景生成带追踪号的 {@link BaseResponse}。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public final class ResultUtils {

    /**
     * 私有构造器，禁止实例化工具类。
     */
    private ResultUtils() {
    }

    /**
     * 构造携带数据的成功响应。
     *
     * @param data 响应数据
     * @param <T> 数据类型
     * @return 成功响应
     */
    public static <T> BaseResponse<T> success(T data) {
        return new BaseResponse<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(),
                data, TraceContext.currentOrNew());
    }

    /**
     * 构造不携带数据的成功响应。
     *
     * @param <T> 数据类型
     * @return 成功响应
     */
    public static <T> BaseResponse<T> success() {
        return success(null);
    }

    /**
     * 构造使用错误码默认消息的错误响应。
     *
     * @param errorCode 错误码
     * @param <T> 数据类型
     * @return 错误响应
     */
    public static <T> BaseResponse<T> error(ErrorCode errorCode) {
        return error(errorCode.getCode(), errorCode.getMessage());
    }

    /**
     * 构造使用自定义消息的错误响应。
     *
     * @param errorCode 错误码
     * @param message 错误提示信息
     * @param <T> 数据类型
     * @return 错误响应
     */
    public static <T> BaseResponse<T> error(ErrorCode errorCode, String message) {
        return error(errorCode.getCode(), message);
    }

    /**
     * 构造使用原始错误码与消息的错误响应。
     *
     * @param code 业务错误码
     * @param message 错误提示信息
     * @param <T> 数据类型
     * @return 错误响应
     */
    public static <T> BaseResponse<T> error(int code, String message) {
        return new BaseResponse<>(code, message, null, TraceContext.currentOrNew());
    }
}
