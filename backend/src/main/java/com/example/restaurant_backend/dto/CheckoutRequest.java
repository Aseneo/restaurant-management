package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.DiscountType;
import com.example.restaurant_backend.entity.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 模拟结账请求 DTO。
 * 职责：定义结账时前端提交的字段，按第3天文档 §4.6 合同，
 * 前端只提交优惠方案和支付方式——绝对不能提交应收/实收金额，最终金额由后端重算。
 * 校验规则：优惠类型和支付方式必填且为允许的枚举值；优惠金额必填且不小于 0；
 * “不大于原价”依赖订单金额，在 OrderService 中校验（DTO 拿不到订单上下文）。
 */
public record CheckoutRequest(
        @NotNull(message = "优惠类型不能为空")
        DiscountType discountType,

        @NotNull(message = "优惠金额不能为空")
        @DecimalMin(value = "0.00", message = "优惠金额不能小于 0")
        @Digits(integer = 8, fraction = 2, message = "优惠金额最多保留两位小数")
        BigDecimal discountAmount,

        @NotNull(message = "支付方式不能为空")
        PaymentMethod paymentMethod
) {
}
