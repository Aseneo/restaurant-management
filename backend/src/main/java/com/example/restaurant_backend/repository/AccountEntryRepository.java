package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.AccountEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 收入账目数据访问层，负责 account_entry 表的增删改查。
 * 自定义查询：按订单查询账目、判断某订单是否已入账，
 * 用于结账前防重复入账校验和订单详情组装。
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
}
