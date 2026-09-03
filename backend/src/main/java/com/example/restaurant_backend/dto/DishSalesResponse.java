package com.example.restaurant_backend.dto;

import java.math.BigDecimal;

/**
 * 全量菜品销售分析响应（追加开发 §8.3）。
 * - 当前菜品：categoryId/categoryName 取当前菜单，dishStatus 为 ON_SALE/OFF_SALE；
 *   即使近段时间销量为 0 也返回（zeroSales=true），方便管理员识别滞销；
 * - 已删除菜品：若历史明细里还有销量，按快照菜名保留一行，dishStatus 返回 "DELETED"（仅报表字符串，不改枚举），
 *   categoryId/categoryName 为 null（菜已删，不绑分类），名称取该菜品最近一笔明细的快照；
 * - salesRank：按"销量降序→原价销售额降序→名称升序"排序后的名次。
 */
public record DishSalesResponse(
        Long dishId,
        String dishName,
        Long categoryId,
        String categoryName,
        int quantity,
        BigDecimal originalSalesAmount,
        int salesRank,
        String dishStatus,
        boolean zeroSales
) {
}
