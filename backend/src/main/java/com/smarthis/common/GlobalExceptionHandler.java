package com.smarthis.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<?> business(BusinessException e) {
        return ResponseEntity.status(e.code())
                .body(Result.error(e.code(), e.getMessage(), e.data()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> handle(Exception e) {
        return switch (e) {
            case AccessDeniedException ignored -> error(403, "无权限");
            case DuplicateKeyException ignored -> error(409, "记录已存在");
            case ConcurrencyFailureException ignored -> error(409, "并发冲突，请重试");
            case DataIntegrityViolationException ignored -> error(400, "请检查字段长度及数值范围");
            case HttpMessageNotReadableException ignored -> error(400, "请求格式错误");
            case MethodArgumentTypeMismatchException ignored -> error(400, "参数类型错误");
            case ErrorResponse r ->
                    error(
                            r.getStatusCode().value(),
                            r.getStatusCode().value() == 404 ? "资源不存在" : "请求参数或方法错误");
            default -> {
                log.error("请求处理失败", e);
                yield error(500, "服务端异常");
            }
        };
    }

    private ResponseEntity<?> error(int code, String message) {
        return ResponseEntity.status(code).body(Result.error(code, message, null));
    }
}
