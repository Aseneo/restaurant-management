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

/**
 * 餐桌实体，映射数据库表 dining_table。
 * 类名使用 DiningTable 而不是 Table：Table 容易与 SQL/JPA 保留字冲突。
 * 餐桌状态由后续就餐流程控制流转；桌台管理接口不允许手工修改状态（追加开发 §7）。
 * 追加开发 §7.1 新增：
 * - area：所属区域（大厅/包厢…），可为空，DTO 组装层对空值补默认"大厅"（旧数据兼容）；
 * - enabled：是否投入使用，Boolean 而非 boolean——旧数据加列后为空视为启用，避免历史桌台
 *   一升级就被"停用"；enabled=false 表示维修/不再使用，历史订单仍可凭原 tableId/tableNo 查询。
 * table_no 加唯一约束：桌号由管理员维护，重复桌号会让收银选桌无法区分两张桌。
 */
@Entity
@Table(name = "dining_table",
        uniqueConstraints = @UniqueConstraint(name = "uk_dining_table_table_no", columnNames = "table_no"))
public class DiningTable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 桌号，例如 T01、A08；系统内唯一，是前端展示和收银选桌的依据。 */
    @Column(name = "table_no", length = 20, nullable = false)
    private String tableNo;

    /** 可容纳人数（座位数），范围 1—50。 */
    private Integer capacity;

    /** 所属区域，例如"大厅""包厢"；旧数据为空时 DTO 层补默认"大厅"。 */
    @Column(length = 50)
    private String area;

    /** 是否投入使用：false=维修/停用（收银不可见、不可开台），null 按启用处理。 */
    private Boolean enabled;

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

    public String getArea() {
        return area;
    }

    public void setArea(String area) {
        this.area = area;
    }

    /** 是否启用：可能为 null（旧数据），调用方按 true（启用）处理。 */
    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public TableStatus getStatus() {
        return status;
    }

    public void setStatus(TableStatus status) {
        this.status = status;
    }
}
