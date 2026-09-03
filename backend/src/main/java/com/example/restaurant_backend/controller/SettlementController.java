package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.SettlementRequest;
import com.example.restaurant_backend.dto.SettlementResponse;
import com.example.restaurant_backend.service.SettlementService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 日结接口（第4天文档 §4.4）：生成与查询入口。
 * 生成接口只接收营业日期，订单数和金额全部由 SettlementService 重算；
 * 日结没有修改/删除接口——日结一经生成即生效（当天禁止再结账），不存在反结账。
 */
@RestController
@RequestMapping("/api/v1/settlements")
public class SettlementController {

    private final SettlementService settlementService;

    /**
     * 构造方法注入 SettlementService。
     */
    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    /**
     * POST /api/v1/settlements
     * 生成日结：请求体 { "businessDate": "2026-09-03" }。
     * 校验：日期必填、不能是未来日期、当天必须有已支付订单、不能重复日结、
     * 订单/支付/账目三方金额一致；失败均返回 400 并带中文原因。
     */
    @PostMapping
    public ApiResponse<SettlementResponse> create(@Valid @RequestBody SettlementRequest request) {
        return ApiResponse.success(settlementService.generateSettlement(request.businessDate()));
    }

    /**
     * GET /api/v1/settlements?startDate=&endDate=
     * 历史日结查询：两个日期均可选，包含首尾营业日期，按营业日期倒序返回。
     */
    @GetMapping
    public ApiResponse<List<SettlementResponse>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.success(settlementService.listSettlements(startDate, endDate));
    }
}
