package com.example.restaurant_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日结实体，映射数据库表 daily_settlement（第4天文档 §4.4）。
 * 保存"某个营业日"的日结结果：当天已支付订单数、作废订单数和四类金额汇总，
 * 由 SettlementService 在一个事务内根据订单、支付记录、收入账目重算生成。
 * 关键设计：
 * 1. business_date 唯一约束（实体注解 + 数据库索引两层保证）：
 *    同一营业日只能日结一次，Service 先查后存给明确 400 提示，并发穿透时由唯一索引兜底转 409；
 * 2. 金额列统一 precision=12, scale=2：日结是财务对账结果，必须与订单/账目一致的
 *    两位小数 BigDecimal，绝不使用 double，避免 0.1+0.2 这类精度误差；
 * 3. confirmedAt 为日结完成时间；日结记录只增不改不删（财务凭证性质），
 *    生成后当天不允许再结账（保护见 OrderService.checkout）。
 */
@Entity
@Table(name = "daily_settlement",
        uniqueConstraints = @UniqueConstraint(name = "uk_daily_settlement_business_date",
                columnNames = "business_date"))
public class DailySettlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 营业日期（自然日，日结的唯一键）：例如 2026-09-03。 */
    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    /** 该日已支付（PAID）订单数，由 SettlementService 按支付时间统计。 */
    @Column(name = "paid_order_count", nullable = false)
    private Integer paidOrderCount;

    /** 该日作废（VOIDED）订单数，按作废时间统计。 */
    @Column(name = "voided_order_count", nullable = false)
    private Integer voidedOrderCount;

    /** 已支付订单原价合计（优惠前）。 */
    @Column(name = "original_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal originalAmount;

    /** 已支付订单优惠合计。 */
    @Column(name = "discount_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal discountAmount;

    /** 已支付订单应收合计 = 原价 - 优惠。 */
    @Column(name = "receivable_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal receivableAmount;

    /** 已支付订单实收合计；生成前必须与支付记录、收入账目合计完全一致。 */
    @Column(name = "paid_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal paidAmount;

    /** 作废订单原价合计（取作废前订单上保存的原价金额，不重新计算）。 */
    @Column(name = "voided_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal voidedAmount;

    /** 日结完成时间（本机时间），用于审计"何时做的日结"。 */
    @Column(name = "confirmed_at", nullable = false)
    private LocalDateTime confirmedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public void setBusinessDate(LocalDate businessDate) {
        this.businessDate = businessDate;
    }

    public Integer getPaidOrderCount() {
        return paidOrderCount;
    }

    public void setPaidOrderCount(Integer paidOrderCount) {
        this.paidOrderCount = paidOrderCount;
    }

    public Integer getVoidedOrderCount() {
        return voidedOrderCount;
    }

    public void setVoidedOrderCount(Integer voidedOrderCount) {
        this.voidedOrderCount = voidedOrderCount;
    }

    public BigDecimal getOriginalAmount() {
        return originalAmount;
    }

    public void setOriginalAmount(BigDecimal originalAmount) {
        this.originalAmount = originalAmount;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public void setDiscountAmount(BigDecimal discountAmount) {
        this.discountAmount = discountAmount;
    }

    public BigDecimal getReceivableAmount() {
        return receivableAmount;
    }

    public void setReceivableAmount(BigDecimal receivableAmount) {
        this.receivableAmount = receivableAmount;
    }

    public BigDecimal getPaidAmount() {
        return paidAmount;
    }

    public void setPaidAmount(BigDecimal paidAmount) {
        this.paidAmount = paidAmount;
    }

    public BigDecimal getVoidedAmount() {
        return voidedAmount;
    }

    public void setVoidedAmount(BigDecimal voidedAmount) {
        this.voidedAmount = voidedAmount;
    }

    public LocalDateTime getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(LocalDateTime confirmedAt) {
        this.confirmedAt = confirmedAt;
    }
}
