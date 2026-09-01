package com.example.restaurant_backend.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 餐桌实体，映射数据库表 dining_table。
 * 类名使用 DiningTable 而不是 Table：Table 容易与 SQL/JPA 保留字冲突。
 * 餐桌状态由后续就餐流程控制流转；第二天不允许通过接口手工把餐桌改为 DINING。
 */
@Entity
@Table(name = "dining_table")
public class DiningTable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 桌号，例如 T01、T02；系统内应保持唯一，是前端展示和收银选桌的依据。 */
    private String tableNo;

    /** 可容纳人数（座位数）。 */
    private Integer capacity;

    /** 餐桌状态：IDLE 空闲 / DINING 用餐中，以字符串形式入库。 */
    @Enumerated(EnumType.STRING)
    private TableStatus status;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTableNo() {
        return tableNo;
    }

    public void setTableNo(String tableNo) {
        this.tableNo = tableNo;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public TableStatus getStatus() {
        return status;
    }

    public void setStatus(TableStatus status) {
        this.status = status;
    }
}
