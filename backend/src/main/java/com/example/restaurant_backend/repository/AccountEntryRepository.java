package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.AccountEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 收入账目数据访问层，负责 account_entry 表的增删改查。
 * 自定义查询：按订单查询账目、判断某订单是否已入账，
 * 用于结账前防重复入账校验和订单详情组装；
 * 第4天新增：按营业日期/订单号的条件查询，服务于收入账目接口与日结校验。
 */
public interface AccountEntryRepository extends JpaRepository<AccountEntry, Long> {

    /**
     * 按订单查询收入账目。
     * 查询规则：order_id 建有唯一约束，同一订单至多一条账目，因此返回 Optional。
     */
    Optional<AccountEntry> findByOrderId(Long orderId);

    /**
     * 判断某订单是否已生成账目。
     * 用途：结账前的二次防线（第一道防线是订单状态校验），
     * 防止重复结账产生重复收入，保证日结金额不会虚增。
     */
    boolean existsByOrderId(Long orderId);

    /**
     * 收入账目条件查询（第4天文档 §4.3），两个条件均可选：
     * businessDate 按营业日期精确过滤；orderId 按订单主键精确过滤
     * （订单号由 Service 先转成 orderId 再传进来，账目表不存订单号）。
     * 结果按入账时间 createdAt 倒序（最新入账在前），同一时刻按 id 倒序保证稳定。
     */
    @Query("""
            SELECT e FROM AccountEntry e
            WHERE (:businessDate IS NULL OR e.businessDate = :businessDate)
              AND (:orderId IS NULL OR e.orderId = :orderId)
            ORDER BY e.createdAt DESC, e.id DESC
            """)
    List<AccountEntry> search(@Param("businessDate") LocalDate businessDate,
                              @Param("orderId") Long orderId);

    /**
     * 按营业日期查询该日全部收入账目。
     * 用途（日结）：汇总某营业日的账目金额，与订单实收、支付记录合计做三方一致性校验；
     * 也用于每日营业额报表（文档 §8 指定优先以 account_entry 作为金额来源）。
     */
    List<AccountEntry> findByBusinessDate(LocalDate businessDate);

    /**
     * 按营业日期区间查询收入账目（包含首尾日期）。
     * 用途（每日营业额报表）：一次取回区间内全部入账金额，在 Service 中按日分组，
     * 避免每天一次查询；数据量小，加载整段区间完全可接受。
     */
    List<AccountEntry> findByBusinessDateBetween(LocalDate startDate, LocalDate endDate);
}
