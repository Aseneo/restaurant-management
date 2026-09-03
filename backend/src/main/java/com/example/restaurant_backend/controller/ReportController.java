package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.CategorySalesResponse;
import com.example.restaurant_backend.dto.DailyRevenueReportResponse;
import com.example.restaurant_backend.dto.DishSalesResponse;
import com.example.restaurant_backend.dto.MonthlySummaryResponse;
import com.example.restaurant_backend.dto.PaymentBreakdownResponse;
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
 * 经营报表接口（第4天文档 §4.5/§4.6 + 追加开发 §8）：
 * 每日营业额、热销菜品 Top N、月度经营汇总、品类销售分析、全量菜品销售分析、支付方式构成。
 * 统计口径由 ReportService 保证：只统计 PAID 订单、金额 BigDecimal、菜名用快照；
 * 日期必填（缺一即 400）、倒置 400；monthly-summary 的 month 固定 yyyy-MM 且不允许未来月份；
 * 全部接口仅 ADMIN 可访问（SecurityConfig 的 /api/v1/reports/** 规则强制）。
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

    /**
     * GET /api/v1/reports/monthly-summary?month=2026-09
     * 月度经营汇总：month 固定 yyyy-MM、不允许未来月份；返回营业日数、已日结天数、
     * 订单数、三类金额、客单价与三种支付方式小计（缺失补 0）。
     */
    @GetMapping("/monthly-summary")
    public ApiResponse<MonthlySummaryResponse> monthlySummary(
            @RequestParam(required = false) String month) {
        return ApiResponse.success(reportService.monthlySummary(month));
    }

    /**
     * GET /api/v1/reports/category-sales?startDate=&endDate=
     * 品类销售分析：日期必填、包含首尾；每个品类返回销量、原价销售额与数量/金额占比。
     */
    @GetMapping("/category-sales")
    public ApiResponse<List<CategorySalesResponse>> categorySales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.success(reportService.categorySales(startDate, endDate));
    }

    /**
     * GET /api/v1/reports/dish-sales?startDate=&endDate=&keyword=&categoryId=
     * 全量菜品销售分析：当前菜单全部返回（含零销量、滞销），历史已删除但有销量的菜按快照保留；
     * 排序销量降序→销售额降序→名称升序，附 salesRank。
     */
    @GetMapping("/dish-sales")
    public ApiResponse<List<DishSalesResponse>> dishSales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId) {
        return ApiResponse.success(reportService.dishSales(startDate, endDate, keyword, categoryId));
    }

    /**
     * GET /api/v1/reports/payment-breakdown?startDate=&endDate=
     * 支付方式构成：三种方式都返回（无数据补 0），含订单数/金额及其占比。
     */
    @GetMapping("/payment-breakdown")
    public ApiResponse<List<PaymentBreakdownResponse>> paymentBreakdown(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.success(reportService.paymentBreakdown(startDate, endDate));
    }
}
