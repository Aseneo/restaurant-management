package com.example.restaurant_backend.dto;

import java.math.BigDecimal;

/**
 * 菜单亮点（店长推荐）响应 DTO（追加开发 §6.2 固定合同）。
 * - name/salePrice/description/imageUrl 均来自当前菜品表（亮点展示的是现有菜单）；
 * - recommended 为管理员配置的店长推荐标记；
 * - recentSalesQuantity 只统计"最近 30 个自然日内已支付 PAID 订单"的销量（明细快照数量），
 *   不返回任何销售金额——顾客点餐界面只需要"已售多少份"。
 */
public record MenuHighlightResponse(
        Long dishId,
        String name,
        String categoryName,
        BigDecimal salePrice,
        String description,
        String imageUrl,
        boolean recommended,
        int recentSalesQuantity
) {
}
