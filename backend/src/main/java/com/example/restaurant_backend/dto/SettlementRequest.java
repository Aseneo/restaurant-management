package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 日结生成请求 DTO（第4天文档 §4.4）。
 * 故意只接收 businessDate 一个字段：订单数、金额全部由后端按当日订单/支付/账目重算，
 * 即使前端提交额外 JSON 字段也会被 Spring 丢弃，无法伪造统计结果。
 */
public record SettlementRequest(
        @NotNull(message = "营业日期不能为空")
        LocalDate businessDate
) {
}
