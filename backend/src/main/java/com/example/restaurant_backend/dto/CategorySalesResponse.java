package com.example.restaurant_backend.dto;

import java.math.BigDecimal;

/**
 * 品类销售分析响应（追加开发 §8.2）。
 * 金额是订单优惠分摊前的明细快照小计（原价销售额），字段语义必须明示"原价"——
 * 本轮不发明品类优惠后净收入，避免与实收口径混淆。
 * quantityShare/amountShare 为数量/金额占全部分类的百分比，保留两位小数（如 75.00 表示 75%）。
 */
public record CategorySalesResponse(
        Long categoryId,
        String categoryName,
        int quantity,
        BigDecimal originalSalesAmount,
        BigDecimal quantityShare,
        BigDecimal amountShare
) {
}
