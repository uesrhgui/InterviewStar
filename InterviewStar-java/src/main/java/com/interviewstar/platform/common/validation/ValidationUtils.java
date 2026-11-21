package com.interviewstar.platform.common.validation;

import com.interviewstar.platform.common.exception.BusinessException;
import com.interviewstar.platform.common.exception.ErrorCode;

public final class ValidationUtils {

    private ValidationUtils() {
    }

    public static <T> T requireNonNull(T value, String message) {
        if (value == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, message);
        }
        return value;
    }

    public static String requireNotBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, message);
        }
        return value.trim();
    }

    public static void requireTrue(boolean condition, String message) {
        if (!condition) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, message);
        }
    }
}
