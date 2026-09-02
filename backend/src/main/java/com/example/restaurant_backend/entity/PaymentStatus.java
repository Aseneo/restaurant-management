package com.example.restaurant_backend.entity;

/**
 * 模拟支付结果状态。
 * 本期唯一的合法取值是 SUCCESS：模拟支付总是立即成功，不设计 PENDING/FAILED 状态。
 * 设计为枚举而不是布尔值，是为了给将来接入真实支付时保留扩展空间，
 * 避免届时必须修改已有表结构；结账写入支付记录时固定使用 SUCCESS。
 */
public enum PaymentStatus {
    /** 支付成功（本期固定值）。 */
    SUCCESS
}
