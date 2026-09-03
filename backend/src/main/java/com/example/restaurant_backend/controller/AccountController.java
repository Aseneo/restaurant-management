package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.AccountEntryResponse;
import com.example.restaurant_backend.service.AccountService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 收入账目接口（第4天文档 §4.3）：只读查询入口。
 * 账目没有新增/删除端点——收入账目只能由结账事务生成，前端不能自行造账或消账。
 */
@RestController
@RequestMapping("/api/v1/account-entries")
public class AccountController {

    private final AccountService accountService;

    /**
     * 构造方法注入 AccountService，由 Spring 自动装配。
     */
    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    /**
     * GET /api/v1/account-entries?businessDate=&orderNo=
     * 收入账目条件查询：businessDate 格式固定 yyyy-MM-dd（可选），
     * orderNo 按订单号筛选（可选），结果按入账时间 createdAt 倒序。
     * 两个参数都省略时返回全部账目。
     */
    @GetMapping
    public ApiResponse<List<AccountEntryResponse>> listEntries(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
            @RequestParam(required = false) String orderNo) {
        return ApiResponse.success(accountService.listEntries(businessDate, orderNo));
    }
}
