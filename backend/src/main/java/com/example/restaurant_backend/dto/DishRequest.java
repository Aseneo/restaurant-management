package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.DishStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 新增/编辑菜品的请求 DTO。
 * 职责：定义前端提交的字段与校验规则，不包含服务端生成的字段（id、categoryName）。
 * 校验规则与后端第2天文档 §3.3 合同一致：categoryId 必填；菜名非空且不超过 100 字；
 * 售价必填且大于 0；状态必填且只能为 ON_SALE/OFF_SALE；描述不超过 255 字。
 * 追加开发 §6.1 新增：imageUrl 可为空且不超过 255 字符（只存相对地址或合法 URL 字符串，不做上传）；
 * recommended 可选——不传（null）按 false 处理（"必填或默认 false"）。
 */
public record DishRequest(
        @NotNull(message = "分类不能为空")
        Long categoryId,

        @NotBlank(message = "菜名不能为空")
        @Size(max = 100, message = "菜名不能超过 100 个字符")
        String name,

        @NotNull(message = "售价不能为空")
        @DecimalMin(value = "0.01", message = "售价必须大于 0")
        BigDecimal salePrice,

        @NotNull(message = "菜品状态不能为空")
        DishStatus status,

        @Size(max = 255, message = "描述不能超过 255 个字符")
        String description,

        @Size(max = 255, message = "图片地址不能超过 255 个字符")
        String imageUrl,

        Boolean recommended
) {
}
