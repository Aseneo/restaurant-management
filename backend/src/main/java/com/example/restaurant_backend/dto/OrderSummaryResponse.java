package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.PaymentMethod;
import com.example.restaurant_backend.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 历史订单列表项 DTO（第4天文档 §4.2 固定合同）。
 * 与订单详情不同，列表项不需要明细数组和完整支付/账目对象，
 * 只带支付方式与支付状态两个字段，供前端列表展示与筛选。
 * 说明：OPEN 订单没有支付记录，因此 paymentMethod/paymentStatus 为 null；
 * PAID 订单两者必有值；VOIDED 订单同样为 null（作废不会产生支付）。
 * 列表项点击后前端复用 GET /api/v1/orders/{id} 查询完整详情，不重复造详情 DTO。
 */
public record OrderSummaryResponse(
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
        PaymentMethod paymentMethod,
        PaymentStatus paymentStatus
) {
}
