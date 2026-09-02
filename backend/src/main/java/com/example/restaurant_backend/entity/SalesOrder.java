package com.example.restaurant_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 销售订单实体，映射数据库表 sales_order（订单头）。
 * 负责保存一张订单的总体信息：对应哪张餐桌、当前状态、四项金额和三个时间点。
 * 只保存 tableId 外键 ID，不配置 JPA 关联关系，避免 JSON 序列化无限嵌套；
 * 明细、支付和账目通过订单 ID 单独查询，由 DTO 统一组装。
 * 业务规则（开台校验、结账事务、作废）全部在 OrderService，本实体只保存状态。
 */
@Entity
@Table(name = "sales_order",
        uniqueConstraints = @UniqueConstraint(name = "uk_sales_order_no", columnNames = "order_no"),
        indexes = {
                @Index(name = "idx_sales_order_table_status", columnList = "table_id, status"),
                @Index(name = "idx_sales_order_opened_at", columnList = "opened_at")
        })
public class SalesOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 对外展示的订单号，例如 SO202609020001。
     * 唯一约束防止并发开台生成重复号；由 OrderService 按“前缀+日期+序号”生成。
     */
    @Column(length = 32, nullable = false)
    private String orderNo;

    /** 对应餐桌主键 ID；配合 status 建立联合索引，用于查询“某桌是否存在未结账订单”。 */
    @Column(nullable = false)
    private Long tableId;

    /** 订单状态：OPEN / PAID / VOIDED；以字符串入库，便于直接查看 SQL 数据。 */
    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private OrderStatus status;

    /** 原价 = 所有明细小计之和，结账前固定为 0，结账时由后端重新计算，禁止相信前端金额。 */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal originalAmount;

    /** 优惠金额：OPEN 阶段保持 0，结账时按优惠方案计算；必须不大于原价。 */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal discountAmount;

    /** 应收金额 = 原价 - 优惠；统一由后端计算并落库，前端不得提交该值。 */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal receivableAmount;

    /** 实收金额：OPEN 阶段为 0，结账成功后等于应收金额。 */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal paidAmount;

    /** 开台时间：创建 OPEN 订单时写入，用于按营业日统计订单数与营业额。 */
    @Column(nullable = false)
    private LocalDateTime openedAt;

    /** 结账时间：订单变为 PAID 时写入；未结账订单为 null。 */
    private LocalDateTime paidAt;

    /** 作废时间：订单变为 VOIDED 时写入；未作废订单为 null。 */
    private LocalDateTime voidedAt;

    /** 作废原因：去掉首尾空格后非空且不超过 255 字符，由 OrderService 校验。 */
    @Column(length = 255)
    private String voidReason;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public Long getTableId() {
        return tableId;
    }

    public void setTableId(Long tableId) {
        this.tableId = tableId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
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

    public LocalDateTime getOpenedAt() {
        return openedAt;
    }

    public void setOpenedAt(LocalDateTime openedAt) {
        this.openedAt = openedAt;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public LocalDateTime getVoidedAt() {
        return voidedAt;
    }

    public void setVoidedAt(LocalDateTime voidedAt) {
        this.voidedAt = voidedAt;
    }

    public String getVoidReason() {
        return voidReason;
    }

    public void setVoidReason(String voidReason) {
        this.voidReason = voidReason;
    }
}
