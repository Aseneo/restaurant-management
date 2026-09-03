package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.DailySettlement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 日结数据访问层，负责 daily_settlement 表的增查。
 * 说明：本表只有"生成日结"一个写入入口（SettlementService），没有修改/删除接口，
 * 因此这里只暴露存在性判断、按营业日查询和区间查询：
 * 1. existsByBusinessDate 用于"重复日结"业务校验和"已日结日期禁止结账"校验；
 * 2. search 用于历史日结列表，按营业日期倒序。
 */
public interface DailySettlementRepository extends JpaRepository<DailySettlement, Long> {

    /**
     * 判断某营业日是否已经日结。
     * 用途一：生成日结前拦截重复请求（业务校验，400 提示明确）；
     * 用途二：OrderService.checkout 结账前检查"当天已日结则拒绝结账"，
     *         保证日结结果不会被日结之后的结账破坏（文档 §4.4）。
     */
    boolean existsByBusinessDate(LocalDate businessDate);

    /**
     * 按营业日期精确查询日结记录（business_date 唯一，至多一条）。
     */
    Optional<DailySettlement> findByBusinessDate(LocalDate businessDate);

    /**
     * 历史日结区间查询（文档 §4.4 GET /settlements）：
     * start/end 均可选，包含首尾日期；参数为 null 表示不按该边过滤；
     * 结果按营业日期倒序（新日结在前）。
     */
    @Query("""
            SELECT s FROM DailySettlement s
            WHERE (:start IS NULL OR s.businessDate >= :start)
              AND (:end IS NULL OR s.businessDate <= :end)
            ORDER BY s.businessDate DESC
            """)
    List<DailySettlement> search(@Param("start") LocalDate start,
                                 @Param("end") LocalDate end);
}
