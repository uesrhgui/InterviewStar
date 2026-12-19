package com.interviewstar.interview.common.exception;

import com.interviewstar.interview.common.response.BaseResponse;
import com.interviewstar.interview.common.response.ResultUtils;
import com.interviewstar.interview.common.trace.TraceContext;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器，将业务异常、参数校验失败与框架异常统一转换为标准响应体。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理业务异常，按错误码解析 HTTP 状态并返回统一错误响应。
     *
     * @param exception 业务异常
     * @return 带对应 HTTP 状态的错误响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<BaseResponse<Void>> handleBusinessException(BusinessException exception) {
        HttpStatus status = resolveStatus(exception.getCode());
        log.warn("Business exception code={} traceId={} message={}",
                exception.getCode(), TraceContext.currentOrNew(), exception.getMessage());
        return ResponseEntity.status(status)
                .body(ResultUtils.error(exception.getCode(), exception.getMessage()));
    }

    /**
     * 处理请求体参数校验失败，返回首个字段错误信息。
     *
     * @param exception 方法参数校验异常
     * @return 400 错误响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<BaseResponse<Void>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception) {
        return badRequest(firstFieldError(exception.getBindingResult().getFieldErrors()));
    }

    /**
     * 处理表单或查询参数绑定校验失败，返回首个字段错误信息。
     *
     * @param exception 参数绑定异常
     * @return 400 错误响应
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<BaseResponse<Void>> handleBindException(BindException exception) {
        return badRequest(firstFieldError(exception.getBindingResult().getFieldErrors()));
    }

    /**
     * 处理约束校验失败，返回首个约束冲突提示。
     *
     * @param exception 约束校验异常
     * @return 400 错误响应
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<BaseResponse<Void>> handleConstraintViolation(
            ConstraintViolationException exception) {
        String message = exception.getConstraintViolations().stream()
                .findFirst()
                .map(violation -> violation.getMessage())
                .orElse(ErrorCode.PARAMS_ERROR.getMessage());
        return badRequest(message);
    }

    /**
     * 处理方法级参数校验失败，返回统一的参数错误提示。
     *
     * @param exception 处理方法参数校验异常
     * @return 400 错误响应
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<BaseResponse<Void>> handleHandlerMethodValidation(
            HandlerMethodValidationException exception) {
        return badRequest(ErrorCode.PARAMS_ERROR.getMessage());
    }

    /**
     * 处理请求体不可读或格式错误，返回统一的参数错误提示。
     *
     * @param exception 请求体解析异常
     * @return 400 错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<BaseResponse<Void>> handleUnreadableMessage(
            HttpMessageNotReadableException exception) {
        return badRequest("请求体格式错误");
    }

    /**
     * 处理不支持的 HTTP 请求方法，返回 405 错误响应。
     *
     * @param exception 请求方法不支持异常
     * @return 405 错误响应
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<BaseResponse<Void>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception) {
        return errorResponse(ErrorCode.METHOD_NOT_ALLOWED_ERROR);
    }

    /**
     * 处理静态资源或请求路径不存在，返回 404 错误响应。
     *
     * @param exception 资源未找到异常
     * @return 404 错误响应
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<BaseResponse<Void>> handleNotFound(NoResourceFoundException exception) {
        return errorResponse(ErrorCode.NOT_FOUND_ERROR);
    }

    /**
     * 处理认证失败，返回未登录错误响应。
     *
     * @param exception 认证异常
     * @return 401 错误响应
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<BaseResponse<Void>> handleAuthentication(AuthenticationException exception) {
        return errorResponse(ErrorCode.NOT_LOGIN_ERROR);
    }

    /**
     * 处理权限不足，返回无权限错误响应。
     *
     * @param exception 访问拒绝异常
     * @return 403 错误响应
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<BaseResponse<Void>> handleAccessDenied(AccessDeniedException exception) {
        return errorResponse(ErrorCode.NO_AUTH_ERROR);
    }

    /**
     * 兜底处理未预期异常，记录错误日志并返回系统内部异常响应。
     *
     * @param exception 未预期异常
     * @return 500 错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<BaseResponse<Void>> handleUnexpected(Exception exception) {
        log.error("Unexpected exception type={} traceId={}",
                exception.getClass().getName(), TraceContext.currentOrNew(), exception);
        return errorResponse(ErrorCode.SYSTEM_ERROR);
    }

    /**
     * 构造携带自定义消息的参数错误响应。
     *
     * @param message 错误提示信息
     * @return 400 错误响应
     */
    private ResponseEntity<BaseResponse<Void>> badRequest(String message) {
        return ResponseEntity.badRequest()
                .body(ResultUtils.error(ErrorCode.PARAMS_ERROR, message));
    }

    /**
     * 根据错误码构造对应 HTTP 状态的错误响应。
     *
     * @param errorCode 错误码
     * @return 统一错误响应
     */
    private ResponseEntity<BaseResponse<Void>> errorResponse(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ResultUtils.error(errorCode));
    }

    /**
     * 提取字段校验错误列表中的首个默认提示，缺失时回退到参数错误默认消息。
     *
     * @param errors 字段错误列表
     * @return 首个错误提示
     */
    private String firstFieldError(List<FieldError> errors) {
        return errors.stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse(ErrorCode.PARAMS_ERROR.getMessage());
    }

    /**
     * 根据业务错误码解析对应 HTTP 状态，未匹配时按错误码区间回退。
     *
     * @param code 业务错误码
     * @return 对应 HTTP 状态
     */
    private HttpStatus resolveStatus(int code) {
        for (ErrorCode errorCode : ErrorCode.values()) {
            if (errorCode.getCode() == code) {
                return errorCode.getHttpStatus();
            }
        }
        return code >= 50000
                ? HttpStatus.INTERNAL_SERVER_ERROR
                : HttpStatus.BAD_REQUEST;
    }
}
