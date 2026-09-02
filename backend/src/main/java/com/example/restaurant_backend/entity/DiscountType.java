package com.example.restaurant_backend.entity;

/**
 * 优惠类型。
 * 本期支持两种：NONE（无优惠）与 FULL_REDUCTION（固定金额满减），
 * 不支持折扣比例、会员价等，避免优惠分摊逻辑复杂化。
 * 优惠金额始终由结账请求显式传入、由后端校验（不得小于 0、不得大于原价），
 * 后端不替前端猜测优惠，也不相信前端直接提交的应收金额。
 */
public enum DiscountType {
    /** 无优惠，优惠金额固定为 0。 */
    NONE,
    /** 固定金额扣减：如“满 100 减 10”，金额由 CheckoutRequest.discountAmount 指定。 */
    FULL_REDUCTION
}
