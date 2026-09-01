package com.example.restaurant_backend.exception;

/**
 * 资源不存在异常。
 * 当按 ID 查询的分类、菜品、餐桌等资源不存在时抛出（例如新增菜品时分类 ID 无效、
 * 编辑不存在的菜品）。由 GlobalExceptionHandler 统一转换为 404 响应。
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
