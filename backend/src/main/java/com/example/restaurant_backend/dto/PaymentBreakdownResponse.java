package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.PaymentMethod;

import java.math.BigDecimal;

/**
 * 支付方式构成响应（追加开发 §8.4）。
 * 三种支付方式（CASH / 模拟微信 / 模拟支付宝）都会返回一条，
 * 没有数据的支付方式 orderCount=0、amount=0.00，保证前端图表稳定；
 * orderShare/amountShare 为订单数/金额占全部的百分比（保留两位小数）。
 */
public record PaymentBreakdownResponse(
        PaymentMethod paymentMethod,
        int orderCount,
        BigDecimal amount,
        BigDecimal orderShare,
        BigDecimal amountShare
) {
}
