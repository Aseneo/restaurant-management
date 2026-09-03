package com.example.restaurant_backend.exception;

import com.example.restaurant_backend.common.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器。
 * 职责：把各类异常统一转换成 ApiResponse 格式（code/message/data），
 * 同时返回与错误语义一致的 HTTP 状态码（400/404/409/500），
 * 保证失败响应与成功响应结构一致，且不把 Java 堆栈暴露给前端。
 * 处理范围：Bean Validation 校验失败(400)、请求体/参数格式错误(400)、
 * 业务资源不存在(404)、数据重复或违反约束(409)、以及其他未预期异常(500)。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * @Valid 校验失败（如菜名为空、售价不大于 0），取第一条字段错误信息返回。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage())
                .orElse("请求参数校验失败");
        return errorResponse(HttpStatus.BAD_REQUEST, 400, message);
    }

    /**
     * 请求体 JSON 解析失败（如非法状态值、格式错误）。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException e) {
        return errorResponse(HttpStatus.BAD_REQUEST, 400, "请求格式或状态值错误");
    }

    /**
     * 参数类型转换失败（如 status 传成了 SALE 而不是 ON_SALE/OFF_SALE）。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return errorResponse(HttpStatus.BAD_REQUEST, 400, "请求参数值不合法：" + e.getName());
    }

    /**
     * 资源不存在（分类、菜品、餐桌等按 ID 找不到），对应 404。
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(ResourceNotFoundException e) {
        return errorResponse(HttpStatus.NOT_FOUND, 404, e.getMessage());
    }

    /** 当前会话已失效或对应账号已停用时返回统一 401。 */
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnauthorized(UnauthorizedException e) {
        return errorResponse(HttpStatus.UNAUTHORIZED, 401, e.getMessage());
    }

    /** 违反账号唯一性、最后管理员保护等业务约束时返回统一 409。 */
    @ExceptionHandler(BusinessConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handleConflict(BusinessConflictException e) {
        return errorResponse(HttpStatus.CONFLICT, 409, e.getMessage());
    }

    /**
     * 业务规则冲突（如同一分类下重名菜品）。
     * 不是数据库异常，而是 Service 层的主动校验失败，返回清楚的中文提示。
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException e) {
        return errorResponse(HttpStatus.BAD_REQUEST, 400, e.getMessage());
    }

    /**
     * 数据库层唯一约束或数据完整性冲突，对应 409。
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrity(DataIntegrityViolationException e) {
        log.warn("数据库约束冲突：{}", e.getMessage());
        return errorResponse(HttpStatus.CONFLICT, 409, "数据重复或违反约束");
    }

    /**
     * 请求地址没有对应的控制器或静态资源时返回 404。
     * 必须在通用 Exception 兜底之前单独处理，否则不存在的 URL 会被误报为服务器内部错误。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException e) {
        return errorResponse(HttpStatus.NOT_FOUND, 404, "请求地址不存在");
    }

    /**
     * 其他未预期异常兜底，对应 500；只记录日志，不向前端暴露堆栈。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        log.error("服务器内部错误", e);
        return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, 500, "服务器内部错误");
    }

    /**
     * 统一构造错误响应：HTTP 状态码与 ApiResponse.code 保持一致。
     */
    private ResponseEntity<ApiResponse<Void>> errorResponse(HttpStatus status, int code, String message) {
        return ResponseEntity.status(status).body(ApiResponse.error(code, message));
    }
}
