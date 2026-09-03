package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.AccountEntryType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 收入账目列表项 DTO（第4天文档 §4.3 固定合同）。
 * 说明：账目表只保存 orderId 用于追溯订单，订单号 orderNo 是后端按 orderId
 * 从订单表查询后放入响应的，用于前端显示与筛选，并不冗余写入账目表——
 * 否则改一次订单号就要同步账目表，两处数据容易不一致。
 */
public record AccountEntryResponse(
        Long id,
        Long orderId,
        String orderNo,
        LocalDate businessDate,
        AccountEntryType entryType,
        BigDecimal amount,
        LocalDateTime createdAt
) {
}
