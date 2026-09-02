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
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 收入账目实体，映射数据库表 account_entry。
 * 负责记录每一笔销售实收收入，是日结与经营报表的数据来源。
 * 关键设计一：order_id 建立唯一约束，保证“一笔结账只生成一条账目”，
 * 配合订单状态校验，从根上杜绝“重复结账产生重复收入”。
 * 关键设计二：business_date 按本机结账日期写入，日结和报表按它聚合，
 * 因此日期一旦落库就不应再改动（日结前由事务保证，日结后由报表只读保证）。
 */
@Entity
@Table(name = "account_entry",
        uniqueConstraints = @UniqueConstraint(name = "uk_account_entry_order", columnNames = "order_id"))
public class AccountEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 对应订单主键 ID，唯一约束保证一单一条账目。 */
    @Column(nullable = false)
    private Long orderId;

    /** 营业日期（按结账当天本机日期生成），日结和报表按此日期聚合。 */
    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    /** 账目类型，本期固定为 SALES_INCOME。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", length = 30, nullable = false)
    private AccountEntryType entryType;

    /** 收入金额，单位元；等于订单结账实收金额，由后端写入。 */
    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal amount;

    /** 入账时间，等于结账完成时间。 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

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

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public void setBusinessDate(LocalDate businessDate) {
        this.businessDate = businessDate;
    }

    public AccountEntryType getEntryType() {
        return entryType;
    }

    public void setEntryType(AccountEntryType entryType) {
        this.entryType = entryType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
