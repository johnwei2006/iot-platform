package com.iot.admin.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.servlet.http.HttpServletRequest;

/** 统一异常处理：AppException 按码返回，其余按 500 兜底。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Void>> handleAppException(AppException e, HttpServletRequest request) {
        log.warn("Admin request rejected: {} {} status={} message={}",
                request.getMethod(), request.getRequestURI(), e.getResultCode().getCode(), e.getMessage());
        return ResponseEntity.status(e.getResultCode().getCode())
                .body(ApiResponse.fail(e.getResultCode().getCode(), e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(Exception e) {
        log.error("Unhandled exception", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail(ResultCode.ERROR.getCode(), ResultCode.ERROR.getMessage()));
    }
}
