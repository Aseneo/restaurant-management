package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.UserRole;

import java.time.LocalDateTime;

/** 管理员账号列表使用的安全 DTO；任何情况下都不返回 passwordHash。 */
public record UserResponse(
        Long id,
        String username,
        String displayName,
        UserRole role,
        boolean enabled,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
