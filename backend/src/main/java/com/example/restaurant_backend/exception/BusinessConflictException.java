package com.example.restaurant_backend.exception;

/**
 * 表示请求格式正确，但会破坏业务约束的冲突，例如重复用户名或移除最后一个管理员。
 * 全局异常处理器会把它转换为统一 HTTP 409 响应。
 */
public class BusinessConflictException extends RuntimeException {

    public BusinessConflictException(String message) {
        super(message);
    }
}
