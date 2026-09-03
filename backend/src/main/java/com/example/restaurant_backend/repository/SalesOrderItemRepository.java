package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.SalesOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 销售订单明细数据访问层，负责 sales_order_item 表的增删改查。
 * 自定义查询：按订单加载全部明细、按“订单+菜品”查找已有明细，
 * 分别服务于订单金额重算与“同菜合并数量”规则。
 */
public interface SalesOrderItemRepository extends JpaRepository<SalesOrderItem, Long> {

    /**
     * 查询指定订单的全部明细。
     * 查询规则：按明细主键 id 升序排列，保证购物车展示顺序与下单顺序一致、金额计算可复现。
     */
    List<SalesOrderItem> findByOrderIdOrderByIdAsc(Long orderId);

    /**
     * 查询指定订单中某道菜品的明细。
     * 用途：重复添加同一道菜时按“合并数量”规则在原明细上累加，而不是新建重复行，
     * 保证一张订单里同一道菜只有一行（历史遗留脏数据除外，调用方取第一条并做防御）。
     */
    List<SalesOrderItem> findByOrderIdAndDishId(Long orderId, Long dishId);

    /**
     * 按订单 ID 集合批量查询明细。
     * 用途（热销菜品报表）：先限定日期范围内 PAID 订单 ID，再用一次查询取出这些订单的明细，
     * 绝不直接全表统计——否则 OPEN/VOIDED 等未结账订单的菜也会混进热销榜（常见错误 §12）。
     */
    List<SalesOrderItem> findByOrderIdIn(List<Long> orderIds);
}
