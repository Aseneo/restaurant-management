package com.example.restaurant_backend.entity;

/**
 * 系统账号角色。
 * ADMIN 可以使用全部管理功能；CASHIER 只允许基础数据查询、收银和订单历史查询。
 */
public enum UserRole {
    ADMIN,
    CASHIER
}
