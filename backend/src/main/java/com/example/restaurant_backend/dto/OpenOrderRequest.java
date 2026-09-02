package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 开台请求 DTO。
 * 职责：定义前端开台时提交的字段；按第3天文档 §4.1 合同，前端只需传餐桌 ID。
 * 校验规则：tableId 必填；是否存在、是否 IDLE、是否已有未结账订单由 OrderService 检查。
 */
public record OpenOrderRequest(
        @NotNull(message = "餐桌不能为空")
        Long tableId
) {
}
