package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 销售订单数据访问层，负责 sales_order 表的增删改查。
 * 自定义查询：按“餐桌 + 状态”查询订单，用于开台校验同桌是否已有未结账订单，
 * 以及前端刷新后恢复某张餐桌正在就餐的 OPEN 订单。
 */
public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    /**
     * 查询某张餐桌指定状态下的订单。
     * 查询规则：同一餐桌同一状态理论上最多一条（开台时会有业务校验），
     * 因此返回 Optional；并发场景下由唯一业务规则 + 事务保证，不依赖数据库唯一约束。
     */
    Optional<SalesOrder> findByTableIdAndStatus(Long tableId, OrderStatus status);

    /**
     * 按订单号前缀查询当天号段最大的订单号，用于生成新的可读订单号。
     * 查询规则：orderNo 以指定前缀开头（如 SO20260902）时，按订单号降序取第一条，
     * 即当天已使用的最大序号；无记录时返回空，由 Service 从 1 开始编号。
     */
    Optional<SalesOrder> findTopByOrderNoStartingWithOrderByOrderNoDesc(String prefix);
}
