package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 作废订单请求 DTO。
 * 职责：定义作废时前端提交的字段，按第3天文档 §4.7 合同只有 reason 一个字段。
 * 校验规则：原因去掉首尾空格后必须非空且不超过 255 字符；
 * 作废必须留痕，不能直接删除订单，否则历史账目无法追溯。
 */
public record VoidOrderRequest(
        @NotBlank(message = "作废原因不能为空")
        @Size(max = 255, message = "作废原因不能超过 255 个字符")
        String reason
) {
}
