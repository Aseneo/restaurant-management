package com.example.restaurant_backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 订单明细请求 DTO（添加/修改明细共用）。
 * 职责：定义前端提交的字段；按第3天文档 §4.3/§4.4 合同，
 * 前端只能提交 dishId、quantity、remark——绝对不能提交菜名、单价和小计，
 * 这些由后端从数据库读取在售菜品后快照并计算。
 * 校验规则：dishId 仅在“添加明细”时必填（由 Service 校验，因为 §4.4 的修改请求体不含 dishId，
 * 不能在此强制 @NotNull，否则修改接口会被拦下）；数量必填且为 1—99
 * （合并数量后仍不超过 99，在 Service 层检查）；备注可选且不超过 255 字符。
 */
public record OrderItemRequest(
        Long dishId,

        @NotNull(message = "数量不能为空")
        @Min(value = 1, message = "数量最少为 1")
        @Max(value = 99, message = "数量最多为 99")
        Integer quantity,

        @Size(max = 255, message = "备注不能超过 255 字符")
        String remark
) {
}
