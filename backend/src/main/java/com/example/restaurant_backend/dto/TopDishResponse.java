package com.example.restaurant_backend.dto;

import java.math.BigDecimal;

/**
 * 热销菜品报表项（第4天文档 §4.6）。
 * dishName 取订单明细快照 dishNameSnapshot 而不是当前菜谱名称：
 * 菜谱改名后历史订单仍按当时的菜名统计，删除菜品后报表也不会出现空名称。
 * salesAmount 是明细快照小计之和（优惠前的原价销售额），数量按销售数量合并。
 */
public record TopDishResponse(
        Long dishId,
        String dishName,
        int quantity,
        BigDecimal salesAmount
) {
}
