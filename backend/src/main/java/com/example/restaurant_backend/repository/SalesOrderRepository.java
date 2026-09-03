package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 销售订单数据访问层，负责 sales_order 表的增删改查。
 * 自定义查询：按“餐桌 + 状态”查询订单，用于开台校验同桌是否已有未结账订单，
 * 以及前端刷新后恢复某张餐桌正在就餐的 OPEN 订单；
 * 第4天新增：历史订单可选条件组合查询、按订单号精确查找。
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

    /**
     * 历史订单条件查询（第4天文档 §4.2），所有条件可选：
     * orderNo 模糊匹配（包含子串）、状态/餐桌精确匹配、开台时间落在 [startAt, endBefore) 半开区间；
     * 参数为 null 表示不按该条件过滤。日期用 LocalDateTime 半开区间而不是 LocalDate 比较，
     * 是因为订单时间带时分秒：结束日当天必须取“次日 00:00 之前”，否则结束日当天 15:20 的订单查不到。
     * 结果按 openedAt 倒序（最新在前），同日同时刻按 id 倒序保证顺序稳定。
     * 说明：JPQL 的 “(:param IS NULL OR ...)” 模式在 Hibernate 中可用且会被参数绑定，
     * 与 DishRepository.search 使用的模式一致。
     */
    @Query("""
            SELECT o FROM SalesOrder o
            WHERE (:orderNo IS NULL OR o.orderNo LIKE CONCAT('%', :orderNo, '%'))
              AND (:status IS NULL OR o.status = :status)
              AND (:tableId IS NULL OR o.tableId = :tableId)
              AND (:startAt IS NULL OR o.openedAt >= :startAt)
              AND (:endBefore IS NULL OR o.openedAt < :endBefore)
            ORDER BY o.openedAt DESC, o.id DESC
            """)
    List<SalesOrder> search(@Param("orderNo") String orderNo,
                            @Param("status") OrderStatus status,
                            @Param("tableId") Long tableId,
                            @Param("startAt") LocalDateTime startAt,
                            @Param("endBefore") LocalDateTime endBefore);

    /**
     * 按订单号精确查找订单（order_no 建有唯一约束）。
     * 用途：收入账目查询时，前端只传订单号，后端先转成 orderId 再查账目表；
     * 账目表只保存 orderId（以订单号追溯显示），不重复冗余订单号字段。
     */
    Optional<SalesOrder> findByOrderNo(String orderNo);

    /**
     * 查询某状态下、某时间字段落在 [from, to) 半开区间的订单。
     * 用途（日结/报表）：按"支付时间"筛选该自然日已支付的 PAID 订单。
     * 说明：时间字段（paidAt/voidedAt）为 null 的订单不会被 >= 条件命中，天然排除未结账订单。
     */
    List<SalesOrder> findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(
            OrderStatus status, LocalDateTime from, LocalDateTime to);

    /**
     * 查询某状态下、作废时间落在 [from, to) 半开区间的订单。
     * 用途（日结）：统计某自然日作废（VOIDED）的订单，作废金额取订单原价。
     */
    List<SalesOrder> findByStatusAndVoidedAtGreaterThanEqualAndVoidedAtLessThan(
            OrderStatus status, LocalDateTime from, LocalDateTime to);
}
