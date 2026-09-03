package com.example.restaurant_backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日结响应 DTO（第4天文档 §4.4 固定合同）。
 * 字段含义：
 * - paidOrderCount：当日按支付时间落入该自然日的 PAID 订单数；
 * - voidedOrderCount：当日按作废时间落入该自然日的 VOIDED 订单数；
 * - originalAmount/discountAmount/receivableAmount/paidAmount：来自当日 PAID 订单的钱数汇总；
 * - voidedAmount：作废订单作废前保存的原价合计（作废不产生收入，单独列示便于对账）；
 * - confirmedAt：日结完成时间。
 */
public record SettlementResponse(
        Long id,
        LocalDate businessDate,
        int paidOrderCount,
        int voidedOrderCount,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal receivableAmount,
        BigDecimal paidAmount,
        BigDecimal voidedAmount,
        LocalDateTime confirmedAt
) {
}
