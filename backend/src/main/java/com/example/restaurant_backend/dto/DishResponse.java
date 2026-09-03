package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.DishStatus;

import java.math.BigDecimal;

/**
 * 菜品响应 DTO。
 * 职责：把 Dish 实体转换成前端需要的扁平字段（categoryId + categoryName），
 * 避免把 JPA 的 DishCategory 关联对象直接暴露给前端造成 JSON 嵌套。
 * 字段与后端第2天文档 §3.3 的菜品接口合同完全一致；
 * 追加开发 §6.1 新增 imageUrl 与 recommended——推荐标记对旧数据（null）统一返回 false，
 * 保证历史菜品在新列表里显示为"非推荐"而不是空值。
 */
public record DishResponse(
        Long id,
        Long categoryId,
        String categoryName,
        String name,
        BigDecimal salePrice,
        DishStatus status,
        String description,
        String imageUrl,
        boolean recommended
) {
}
