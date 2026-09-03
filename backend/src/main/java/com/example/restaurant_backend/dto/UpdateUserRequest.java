package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 管理员编辑账号的请求；刻意不包含 username，保证登录名不可修改。 */
public record UpdateUserRequest(
        @NotBlank(message = "请输入显示姓名")
        @Size(max = 50, message = "显示姓名不能超过 50 个字符")
        String displayName,
        @NotNull(message = "请选择角色") UserRole role,
        @NotNull(message = "请选择账号状态") Boolean enabled
) {
}
