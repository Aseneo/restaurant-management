package com.example.restaurant_backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 每日营业额报表中的单日数据（第4天文档 §4.5）。
 * 金额来源优先使用 income 账目（account_entry.businessDate + amount），代表实际入账；
 * 订单数来自同日 PAID 订单（按支付时间统计，与日结口径一致）。
 * 没有收入的日期也会返回一条记录，paidAmount 为 0.00，保证图表按日连续展示。
 */
public record DailyRevenueResponse(
        LocalDate businessDate,
        int paidOrderCount,
        BigDecimal paidAmount
) {
}
