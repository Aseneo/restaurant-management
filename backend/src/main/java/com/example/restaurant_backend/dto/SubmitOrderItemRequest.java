package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 整单提交中的单个菜品项（追加开发文档 §5.1）。
 * 前端只允许提交 dishId、quantity、remark：
 * 菜名、单价、小计一律由后端从菜品表读取并快照计算，含金额字段的请求会被 Spring 直接丢弃。
 */
public record SubmitOrderItemRequest(
        @NotNull(message = "菜品不能为空")
        Long dishId,

        @NotNull(message = "数量不能为空")
        @Min(value = 1, message = "数量最少为 1")
        @Max(value = 99, message = "数量最多为 99")
        Integer quantity,

        @Size(max = 255, message = "备注不能超过 255 字符")
        String remark
) {
}
