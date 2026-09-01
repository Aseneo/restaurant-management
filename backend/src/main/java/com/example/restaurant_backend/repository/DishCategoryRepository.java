package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.DishCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DishCategoryRepository extends JpaRepository<DishCategory, Long> {

    /**
     * 查询所有启用的分类，按排序号升序排列。
     */
    List<DishCategory> findByEnabledTrueOrderBySortNoAsc();

    /**
     * 根据分类名称查询分类。
     */
    Optional<DishCategory> findByName(String name);
}
