package com.interviewstar.interview.common.exception;

/**
 * 条件断言工具，条件成立时抛出业务异常，用于简化参数与状态校验。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public final class ThrowUtils {

    /**
     * 私有构造器，禁止实例化工具类。
     */
    private ThrowUtils() {
    }

    /**
     * 条件成立时抛出使用错误码默认消息的业务异常。
     *
     * @param condition 断言条件，为 true 时抛出异常
     * @param errorCode 错误码
     */
    public static void throwIf(boolean condition, ErrorCode errorCode) {
        if (condition) {
            throw new BusinessException(errorCode);
        }
    }

    /**
     * 条件成立时抛出使用指定消息的业务异常。
     *
     * @param condition 断言条件，为 true 时抛出异常
     * @param errorCode 错误码
     * @param message 异常提示信息
     */
    public static void throwIf(boolean condition, ErrorCode errorCode, String message) {
        if (condition) {
            throw new BusinessException(errorCode, message);
        }
    }

    /**
     * 条件成立时抛出指定的运行时异常。
     *
     * @param condition 断言条件，为 true 时抛出异常
     * @param exception 待抛出的运行时异常
     */
    public static void throwIf(boolean condition, RuntimeException exception) {
        if (condition) {
            throw exception;
        }
    }
}
