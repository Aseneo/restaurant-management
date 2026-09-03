package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.NotBlank;

/** 登录请求只接收用户名和明文密码；明文只用于本次 BCrypt 校验，不会保存。 */
public record LoginRequest(
        @NotBlank(message = "请输入用户名") String username,
        @NotBlank(message = "请输入密码") String password
) {
}
