package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.DailyRevenueReportResponse;
import com.example.restaurant_backend.dto.TopDishResponse;
import com.example.restaurant_backend.service.ReportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 经营报表接口（第4天文档 §4.5/§4.6）：每日营业额与热销菜品 Top N，只读。
 * 统计口径由 ReportService 保证：只统计 PAID 订单、金额 BigDecimal、菜名用快照；
 * 日期必填（缺一即 400），倒置 400，top-dishes 的 limit 默认 10 且范围 1—20。
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    /**
     * 构造方法注入 ReportService。
     */
    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /**
     * GET /api/v1/reports/daily-revenue?startDate=2026-09-01&endDate=2026-09-03
     * 每日营业额报表：两个日期必填、包含首尾；返回区间概览（totalPaidOrderCount/totalPaidAmount）
     * 与逐日记录（无收入日期补 0.00）。
     */
    @GetMapping("/daily-revenue")
    public ApiResponse<DailyRevenueReportResponse> dailyRevenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.success(reportService.dailyRevenue(startDate, endDate));
    }

    /**
     * GET /api/v1/reports/top-dishes?startDate=2026-09-01&endDate=2026-09-03&limit=10
     * 热销菜品 Top N：日期必填；limit 默认 10，范围 1—20；
     * 只统计 PAID 订单明细，按数量降序、数量相同按销售额降序。
     */
    @GetMapping("/top-dishes")
    public ApiResponse<List<TopDishResponse>> topDishes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer limit) {
        return ApiResponse.success(reportService.topDishes(startDate, endDate, limit));
    }
}
