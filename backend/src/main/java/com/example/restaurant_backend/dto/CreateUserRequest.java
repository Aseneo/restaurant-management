package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 管理员创建账号的请求；用户名创建后不可修改。 */
public record CreateUserRequest(
        @NotBlank(message = "请输入用户名")
        @Pattern(regexp = "^[A-Za-z0-9_]{4,50}$", message = "用户名须为 4—50 位字母、数字或下划线")
        String username,
        @NotBlank(message = "请输入显示姓名")
        @Size(max = 50, message = "显示姓名不能超过 50 个字符")
        String displayName,
        @NotNull(message = "请选择角色") UserRole role,
        @NotBlank(message = "请输入初始密码")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "密码须为 8—64 位，并同时包含字母和数字")
        String password
) {
}
