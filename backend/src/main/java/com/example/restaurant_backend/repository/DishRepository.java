package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * 菜品数据访问层，负责 dish 表的增删改查。
 * 自定义查询：按关键词、分类、状态三个可选条件筛选菜品；
 * 条件为 null 时表示不过滤（不传即返回全部），供基础数据接口查询使用。
 */
public interface DishRepository extends JpaRepository<Dish, Long> {

    /**
     * 按可选条件查询菜品，同时支持组合筛选。
     * 查询规则：
     * 1. keyword 不为空时按菜名模糊匹配（包含关键词）；
     * 2. categoryId 不为空时只查该分类下的菜品；
     * 3. status 不为空时只查该状态的菜品；
     * 4. 三个参数均为 null 时返回全部菜品；
     * 5. 结果按主键 id 升序，保证前端展示顺序稳定。
     * 说明：这里使用 JPQL 而不是 Spring Data 派生方法，因为派生方法对 null 参数会生成
     * “字段 IS NULL”条件，无法实现“参数为空则忽略该条件”的合同。
     */
    @Query("""
            SELECT d FROM Dish d
            WHERE (:keyword IS NULL OR d.name LIKE CONCAT('%', :keyword, '%'))
              AND (:categoryId IS NULL OR d.category.id = :categoryId)
              AND (:status IS NULL OR d.status = :status)
            ORDER BY d.id ASC
            """)
    List<Dish> search(@Param("keyword") String keyword,
                      @Param("categoryId") Long categoryId,
                      @Param("status") DishStatus status);

    /**
     * 判断指定分类下是否已存在同名菜品。
     * 用途：新增菜品前阻止同分类重名，避免覆盖旧数据。
     */
    boolean existsByCategory_IdAndName(Long categoryId, String name);

    /**
     * 判断指定分类下是否已存在同名菜品，但排除某一道菜自身。
     * 用途：编辑菜品时，允许保留自己的原名，只拦截“与分类下其他菜品重名”。
     */
    boolean existsByCategory_IdAndNameAndIdNot(Long categoryId, String name, Long excludeId);
}
