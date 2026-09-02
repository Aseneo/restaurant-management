package com.example.restaurant_backend.entity;

/**
 * 销售订单状态。
 * 负责描述一张订单从开台到结束的生命周期，只允许三种状态：
 * OPEN（未结账）、PAID（已结账）、VOIDED（已作废），不设计中间状态。
 * 状态流转由 OrderService 校验并执行：OPEN → PAID（结账成功）、OPEN → VOIDED（作废）；
 * PAID 和 VOIDED 是终态，不能再被修改或恢复，防止历史账目被改动。
 */
public enum OrderStatus {
    /** 未结账：可以继续点菜、修改数量、结账或作废。 */
    OPEN,
    /** 已结账：仅允许查看；不可修改明细、不可重复结账。 */
    PAID,
    /** 已作废：仅允许查看作废原因；不可恢复为 OPEN。 */
    VOIDED
}
