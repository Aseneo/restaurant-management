package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.PaymentMethod;

import java.math.BigDecimal;

/**
 * 月度汇总中的单种支付方式小计（追加开发 §8.1）。
 * 每种支付方式返回订单数（=支付记录条数，一单一笔）与实收金额；
 * 没有支付数据的支付方式也返回一条，amount 为 0.00，方便前端稳定绘图。
 */
public record MonthlyPaymentSummary(
        PaymentMethod paymentMethod,
        int orderCount,
        BigDecimal amount
) {
}
