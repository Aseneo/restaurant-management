package com.example.restaurant_backend.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * 菜品实体，映射数据库表 dish。
 * 负责菜品基础数据；通过 category 与 DishCategory 建立“多道菜属于一个分类”的多对一关联。
 * 接口返回请使用 DishResponse DTO，不要把本实体直接暴露给前端，避免泄露 JPA 关联关系。
 */
@Entity
@Table(name = "dish")
public class Dish {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 所属分类，多对一关联。
     * category_id 外键指向 dish_category 表主键；新增/编辑菜品时按 id 校验分类必须存在。
     */
    @ManyToOne
    @JoinColumn(name = "category_id")
    private DishCategory category;

    /** 菜名，长度上限 100 字符，同一分类下不允许重名（业务校验在 Service 层）。 */
    private String name;

    /** 售价，单位元；必须用 BigDecimal 避免浮点精度误差，且必须大于 0。 */
    private BigDecimal salePrice;

    /** 售卖状态：ON_SALE 在售 / OFF_SALE 下架，以字符串形式入库。 */
    @Enumerated(EnumType.STRING)
    private DishStatus status;

    /** 菜品描述，长度上限 255 字符，可为空。 */
    private String description;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public DishCategory getCategory() {
        return category;
    }

    public void setCategory(DishCategory category) {
        this.category = category;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getSalePrice() {
        return salePrice;
    }

    public void setSalePrice(BigDecimal salePrice) {
        this.salePrice = salePrice;
    }

    public DishStatus getStatus() {
        return status;
    }

    public void setStatus(DishStatus status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
