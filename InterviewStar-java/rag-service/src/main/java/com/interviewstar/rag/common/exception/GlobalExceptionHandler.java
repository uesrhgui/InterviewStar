package com.interviewstar.rag.common.exception;

import com.interviewstar.rag.common.response.BaseResponse;
import com.interviewstar.rag.common.response.ResultUtils;
import com.interviewstar.rag.common.trace.TraceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * RAG 服务全局异常处理器，将业务异常和未预期异常转换为 Feign 可解码的统一错误响应。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理业务异常并按错误码返回对应 HTTP 状态。
     *
     * @param exception 业务异常
     * @return 标准错误响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<BaseResponse<Void>> handleBusinessException(BusinessException exception) {
        HttpStatus status = resolveStatus(exception.getCode());
        log.warn("RAG business exception code={} traceId={} message={}",
                exception.getCode(), TraceContext.currentOrNew(), exception.getMessage());
        return ResponseEntity.status(status)
                .body(ResultUtils.error(exception.getCode(), exception.getMessage()));
    }

    /**
     * 处理请求体解析失败。
     *
     * @param exception 请求体不可读异常
     * @return 400 错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<BaseResponse<Void>> handleUnreadableMessage(
            HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest()
                .body(ResultUtils.error(ErrorCode.PARAMS_ERROR, "请求体格式错误"));
    }

    /**
     * 处理不存在的请求路径。
     *
     * @param exception 资源未找到异常
     * @return 404 错误响应
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<BaseResponse<Void>> handleNotFound(NoResourceFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ResultUtils.error(ErrorCode.NOT_FOUND_ERROR));
    }

    /**
     * 兜底处理未预期异常并记录错误日志。
     *
     * @param exception 未预期异常
     * @return 500 错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<BaseResponse<Void>> handleUnexpected(Exception exception) {
        log.error("Unexpected RAG exception type={} traceId={}",
                exception.getClass().getName(), TraceContext.currentOrNew(), exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ResultUtils.error(ErrorCode.SYSTEM_ERROR));
    }

    /**
     * 根据业务错误码解析对应 HTTP 状态。
     *
     * @param code 业务错误码
     * @return HTTP 状态
     */
    private HttpStatus resolveStatus(int code) {
        for (ErrorCode errorCode : ErrorCode.values()) {
            if (errorCode.getCode() == code) {
                return errorCode.getHttpStatus();
            }
        }
        return code >= 50000 ? HttpStatus.INTERNAL_SERVER_ERROR : HttpStatus.BAD_REQUEST;
    }
}
