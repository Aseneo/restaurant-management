package com.example.restaurant_backend.exception;

/** 当前会话已无法代表有效账号时使用，由全局处理器转换成统一 HTTP 401 响应。 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
