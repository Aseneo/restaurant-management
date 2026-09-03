package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.UserRole;

/** 当前会话用户的安全视图，不包含密码哈希和账号维护时间。 */
public record CurrentUserResponse(
        Long id,
        String username,
        String displayName,
        UserRole role
) {
}
