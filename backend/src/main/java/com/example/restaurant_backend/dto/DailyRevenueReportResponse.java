package com.example.restaurant_backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 每日营业额报表响应（第4天文档 §4.5 固定合同）。
 * startDate/endDate 回显请求区间；totalPaidOrderCount/totalPaidAmount 是区间概览，
 * 由后端汇总——前端营业额概览直接显示这两个字段，不得自行汇总金额，
 * 防止前端四舍五入或漏算造成概览与逐日数据不一致。
 */
public record DailyRevenueReportResponse(
        LocalDate startDate,
        LocalDate endDate,
        int totalPaidOrderCount,
        BigDecimal totalPaidAmount,
        List<DailyRevenueResponse> records
) {
}
