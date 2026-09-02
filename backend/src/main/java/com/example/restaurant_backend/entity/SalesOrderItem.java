package com.example.restaurant_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * 销售订单明细实体，映射数据库表 sales_order_item。
 * 负责保存“这张订单点了什么菜、当时多少钱”，只保存 orderId 和 dishId 外键 ID。
 * 关键设计：dishNameSnapshot 和 unitPrice 是下单时刻的快照，
 * 之后即使菜品改名或调价，历史订单仍按当时的价格和名称展示与核算；
 * 若不保存快照，改一次菜价就会污染所有历史订单，导致报表与订单对不上。
 */
@Entity
@Table(name = "sales_order_item",
        indexes = @Index(name = "idx_sales_order_item_order", columnList = "order_id"))
public class SalesOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属订单主键 ID，联合索引用于按订单整体加载全部明细。 */
    @Column(nullable = false)
    private Long orderId;

    /** 菜品主键 ID（仅用于追溯来源菜谱，历史价格不从这里取值）。 */
    @Column(nullable = false)
    private Long dishId;

    /** 下单时菜品名称快照；之后菜品改名不影响本订单展示。 */
    @Column(name = "dish_name_snapshot", length = 100, nullable = false)
    private String dishNameSnapshot;

    /** 下单时单价快照，单位元；之后菜品调价不影响本订单金额。 */
    @Column(name = "unit_price", precision = 10, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    /** 点菜数量，规则为 1—99；同菜重复下单时按“合并数量”处理并检查合并后不超上限。 */
    @Column(nullable = false)
    private Integer quantity;

    /** 小计 = unitPrice × quantity，由后端统一计算并保存，前端不得提交小计。 */
    @Column(name = "subtotal_amount", precision = 10, scale = 2, nullable = false)
    private BigDecimal subtotalAmount;

    /** 备注，例如“不要花生”；长度上限 255，可为空。 */
    @Column(length = 255)
    private String remark;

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

    public Long getDishId() {
        return dishId;
    }

    public void setDishId(Long dishId) {
        this.dishId = dishId;
    }

    public String getDishNameSnapshot() {
        return dishNameSnapshot;
    }

    public void setDishNameSnapshot(String dishNameSnapshot) {
        this.dishNameSnapshot = dishNameSnapshot;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getSubtotalAmount() {
        return subtotalAmount;
    }

    public void setSubtotalAmount(BigDecimal subtotalAmount) {
        this.subtotalAmount = subtotalAmount;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }
}
