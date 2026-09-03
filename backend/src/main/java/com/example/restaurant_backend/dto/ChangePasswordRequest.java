package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 用户修改自己密码的请求；必须先提供正确原密码。 */
public record ChangePasswordRequest(
        @NotBlank(message = "请输入原密码") String currentPassword,
        @NotBlank(message = "请输入新密码")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "新密码须为 8—64 位，并同时包含字母和数字")
        String newPassword
) {
}
