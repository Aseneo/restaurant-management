package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.PaymentRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 模拟支付记录数据访问层，负责 payment_record 表的增删改查。
 * 自定义查询：按订单查询支付记录、判断某订单是否已支付，
 * 用于结账前防重复支付校验和订单详情组装。
 */
public interface PaymentRecordRepository extends JpaRepository<PaymentRecord, Long> {

    /**
     * 按订单查询支付记录。
     * 查询规则：order_id 建有唯一约束，同一订单至多一条记录，因此返回 Optional。
     */
    Optional<PaymentRecord> findByOrderId(Long orderId);

    /**
     * 判断某订单是否已有支付记录。
     * 用途：结账前的二次防线（第一道防线是订单状态校验），
     * 即使订单状态被误改，也能阻止重复生成支付记录。
     */
    boolean existsByOrderId(Long orderId);
}
