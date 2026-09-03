package com.example.restaurant_backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 整单提交请求 DTO（追加开发文档 §5.1）。
 * 顾客在前端选好餐桌和菜后一次性提交，后端在同一个事务里创建 OPEN 订单并占用餐桌：
 * - tableId 必填（桌台是否空闲、是否已有未结账订单由 OrderService 在锁内检查）；
 * - items 至少一项（空购物车没有提交意义）；
 * - 每项只允许 dishId/quantity/remark，金额字段一律不存在于本 DTO，
 *   即使前端恶意多传也会被 Spring 忽略（"为什么不能信任前端"：金额必须由后端按数据库价格重算）。
 */
public record SubmitOrderRequest(
        @NotNull(message = "餐桌不能为空")
        Long tableId,

        @NotEmpty(message = "订单明细不能为空")
        List<@Valid SubmitOrderItemRequest> items
) {
}
