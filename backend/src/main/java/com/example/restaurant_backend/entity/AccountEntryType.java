package com.example.restaurant_backend.entity;

/**
 * 收入账目类型。
 * 本期唯一的合法取值是 SALES_INCOME（销售实收收入），由结账成功时自动生成，
 * 前端不提供手工新增账目的入口，避免账目与订单实收不一致。
 * 将来日结调整等场景可在此扩展新枚举值（例如作废调减），但需要同步修改报表口径。
 */
public enum AccountEntryType {
    /** 销售实收收入：金额等于订单结账时的实收金额。 */
    SALES_INCOME
}
