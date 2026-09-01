package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.DiningTable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 餐桌数据访问层，负责 dining_table 表的增删改查。
 */
public interface DiningTableRepository extends JpaRepository<DiningTable, Long> {

    /**
     * 查询所有餐桌。
     * 查询规则：返回全部餐桌，按桌号（tableNo）升序排列，保证收银端选桌顺序稳定。
     */
    List<DiningTable> findAllByOrderByTableNoAsc();
}
