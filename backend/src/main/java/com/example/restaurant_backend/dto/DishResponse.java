package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.DishStatus;

import java.math.BigDecimal;

/**
 * 菜品响应 DTO。
 * 职责：把 Dish 实体转换成前端需要的扁平字段（categoryId + categoryName），
 * 避免把 JPA 的 DishCategory 关联对象直接暴露给前端造成 JSON 嵌套。
 * 字段与后端第2天文档 §3.3 的菜品接口合同完全一致。
 */
public record DishResponse(
        Long id,
        Long categoryId,
        String categoryName,
        String name,
        BigDecimal salePrice,
        DishStatus status,
        String description
) {
}
