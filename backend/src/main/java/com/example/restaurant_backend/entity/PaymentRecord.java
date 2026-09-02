package com.example.restaurant_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 模拟支付记录实体，映射数据库表 payment_record。
 * 负责保存一张已结账订单的支付信息：方式、金额、结果和支付时间。
 * 关键设计：order_id 建立唯一约束，从数据库层面保证“一张订单最多一条支付记录”，
 * 即使前端重复点击结账或代码遗漏状态校验，也不会生成第二条支付记录。
 */
@Entity
@Table(name = "payment_record",
        uniqueConstraints = @UniqueConstraint(name = "uk_payment_record_order", columnNames = "order_id"))
public class PaymentRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 对应订单主键 ID，唯一约束保证一单一支付。 */
    @Column(nullable = false)
    private Long orderId;

    /** 模拟支付方式：CASH / WECHAT_SIMULATED / ALIPAY_SIMULATED。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 30, nullable = false)
    private PaymentMethod paymentMethod;

    /** 支付金额，单位元；结账时由后端按应收金额写入，不等于可随意提交的数值。 */
    @Column(name = "payment_amount", precision = 10, scale = 2, nullable = false)
    private BigDecimal paymentAmount;

    /** 支付结果，本期固定为 SUCCESS。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", length = 30, nullable = false)
    private PaymentStatus paymentStatus;

    /** 支付完成时间，等于订单结账时间。 */
    @Column(name = "paid_at", nullable = false)
    private LocalDateTime paidAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public BigDecimal getPaymentAmount() {
        return paymentAmount;
    }

    public void setPaymentAmount(BigDecimal paymentAmount) {
        this.paymentAmount = paymentAmount;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public void setPaymentStatus(PaymentStatus paymentStatus) {
        this.paymentStatus = paymentStatus;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }
}
