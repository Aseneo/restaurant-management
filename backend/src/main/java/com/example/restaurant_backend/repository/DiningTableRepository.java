package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.DiningTable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * 餐桌数据访问层，负责 dining_table 表的增删改查。
 */
public interface DiningTableRepository extends JpaRepository<DiningTable, Long> {

    /**
     * 以数据库悲观写锁读取餐桌。
     * 开台必须先锁住同一张餐桌，再检查状态和未结账订单；这样两个并发请求不能同时通过检查，
     * 从数据库访问层保证“一张餐桌最多一张 OPEN 订单”的核心业务规则。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select diningTable from DiningTable diningTable where diningTable.id = :id")
    Optional<DiningTable> findByIdForUpdate(@Param("id") Long id);

    /**
     * 查询所有餐桌。
     * 查询规则：返回全部餐桌，按桌号（tableNo）升序排列，保证收银端选桌顺序稳定。
     */
    List<DiningTable> findAllByOrderByTableNoAsc();
}
