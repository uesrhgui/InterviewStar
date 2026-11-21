package com.interviewstar.platform.common.validation;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;

/**
 * 通用参数校验工具，校验失败时抛出参数错误业务异常。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public final class ValidationUtils {

    /**
     * 私有构造器，禁止实例化工具类。
     */
    private ValidationUtils() {
    }

    /**
     * 要求值非空，否则抛出参数错误。
     *
     * @param value 待校验值
     * @param message 校验失败提示
     * @param <T> 值类型
     * @return 非空的原值
     */
    public static <T> T requireNonNull(T value, String message) {
        if (value == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, message);
        }
        return value;
    }

    /**
     * 要求字符串非空白，否则抛出参数错误，成功时返回去除首尾空白后的值。
     *
     * @param value 待校验字符串
     * @param message 校验失败提示
     * @return 去除首尾空白后的字符串
     */
    public static String requireNotBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, message);
        }
        return value.trim();
    }

    /**
     * 要求条件为真，否则抛出参数错误。
     *
     * @param condition 待校验条件
     * @param message 校验失败提示
     */
    public static void requireTrue(boolean condition, String message) {
        if (!condition) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, message);
        }
    }
}
