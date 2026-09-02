package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.AccountEntryType;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.PaymentMethod;
import com.example.restaurant_backend.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单响应 DTO。
 * 职责：把订单、明细、支付、账目组装成第3天文档 §4.2 固定的字段结构，
 * 不用 JPA 实体直接返回，避免暴露关联对象和数据库字段细节。
 * 组装统一由 OrderService.toResponse 完成：OPEN 订单的 payment/accountEntry 为 null、
 * items 为空列表；已结账订单才会带上支付和账目信息。
 */
public record OrderResponse(
        Long id,
        String orderNo,
        Long tableId,
        String tableNo,
        OrderStatus status,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal receivableAmount,
        BigDecimal paidAmount,
        LocalDateTime openedAt,
        LocalDateTime paidAt,
        LocalDateTime voidedAt,
        String voidReason,
        List<OrderItemResponse> items,
        PaymentResponse payment,
        AccountEntryResponse accountEntry
) {

    /**
     * 订单明细响应：dishName/unitPrice 来自下单时快照，
     * 即使菜谱后来改名调价，历史订单仍按快照展示。
     */
    public record OrderItemResponse(
            Long id,
            Long dishId,
            String dishName,
            BigDecimal unitPrice,
            Integer quantity,
            BigDecimal subtotalAmount,
            String remark
    ) {
    }

    /** 模拟支付记录响应；只有已结账订单存在。 */
    public record PaymentResponse(
            Long id,
            PaymentMethod paymentMethod,
            BigDecimal paymentAmount,
            PaymentStatus paymentStatus,
            LocalDateTime paidAt
    ) {
    }

    /** 收入账目响应；只有已结账订单存在。 */
    public record AccountEntryResponse(
            Long id,
            LocalDate businessDate,
            AccountEntryType entryType,
            BigDecimal amount,
            LocalDateTime createdAt
    ) {
    }
}
