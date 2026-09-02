package com.example.restaurant_backend.entity;

/**
 * 模拟支付方式。
 * 本期不接入真实微信/支付宝，只记录用户选择了哪种模拟支付：
 * 现金、模拟微信、模拟支付宝；结账时由 CheckoutRequest 指定，后端只做枚举校验。
 * 后续若接入真实支付网关，可在此扩展新枚举值，但会影响已下单记录的展示。
 */
public enum PaymentMethod {
    /** 现金支付。 */
    CASH,
    /** 模拟微信支付（不调用真实微信接口，只落一条成功记录）。 */
    WECHAT_SIMULATED,
    /** 模拟支付宝支付（不调用真实支付宝接口，只落一条成功记录）。 */
    ALIPAY_SIMULATED
}
