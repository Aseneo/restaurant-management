package com.example.restaurant_backend.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 月度经营汇总响应（追加开发 §8.1 固定合同）。
 * 说明：这是一份"可重复查询"的月度汇总——不生成月结实体、不锁定月份、
 * 不阻止后续补录，也绝不伪装成正式财务归档（正式归档由 daily_settlement 承担）。
 * 口径：只统计该月内按支付时间落入自然月的 PAID 订单（与日结/日报口径一致）；
 * operatingDayCount=有已支付订单的营业日数；settledDayCount=该月已日结的营业日数；
 * averageOrderAmount=paidAmount / paidOrderCount（客单价，两位小数）。
 */
public record MonthlySummaryResponse(
        String month,
        int operatingDayCount,
        int settledDayCount,
        int paidOrderCount,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal paidAmount,
        BigDecimal averageOrderAmount,
        List<MonthlyPaymentSummary> paymentBreakdown
) {
}
