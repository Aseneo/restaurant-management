package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 桌台新增/编辑请求 DTO（追加开发 §7.2）。
 * 只允许提交 tableNo、capacity、area、enabled：
 * 桌台状态（IDLE/DINING）由就餐流程控制，请求里没有 status 字段，
 * 即使前端多传 status 也会被 Spring 丢弃，杜绝"手工把桌台改成 DINING"。
 * enabled 可选：不传（null）按 true（启用）处理，符合文档"默认 true"。
 */
public record TableRequest(
        @NotBlank(message = "桌号不能为空")
        @Size(max = 20, message = "桌号不能超过 20 个字符")
        String tableNo,

        @NotNull(message = "容量不能为空")
        @Min(value = 1, message = "容量最少为 1")
        @Max(value = 50, message = "容量最多为 50")
        Integer capacity,

        @NotBlank(message = "区域不能为空")
        @Size(max = 50, message = "区域不能超过 50 个字符")
        String area,

        Boolean enabled
) {
}
