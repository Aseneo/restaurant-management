package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.MenuHighlightResponse;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.SalesOrderItem;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.SalesOrderItemRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜单亮点服务（追加开发 §6.2）：给顾客点餐界面返回"店长推荐 + 近期人气菜"。
 * 统计口径（全部只读，不存任何排名表）：
 * 1. recentSalesQuantity 只统计"最近 30 个自然日（含今天）内已支付 PAID 订单"的销量，
 *    先查 PAID 订单 ID 再取明细，OPEN/VOIDED 订单绝不混入（避免未结账的菜冒充热销）；
 *    销量取订单明细快照数量，菜品删除后历史销量仍按 dishId 累计；
 * 2. 只返回当前 ON_SALE 菜品，名字/价格用当前菜单值；
 * 3. 筛选规则：店长推荐必出现（即使近 30 天零销量）；非推荐菜品必须有近期销量，
 *    否则"全部菜都叫亮点"就没有推荐意义；
 * 4. 排序：推荐优先 → 近期销量降序 → 菜品 ID 升序（保证前端刷新顺序稳定）；
 * 5. limit 默认 6，范围 1—12，越界返回 400。
 */
@Service
public class MenuService {

    /** 推荐接口默认返回条数（文档 §6.2）。 */
    private static final int DEFAULT_LIMIT = 6;
    /** 推荐接口允许的最大条数。 */
    private static final int MAX_LIMIT = 12;
    /** "最近 30 个自然日"：从今天往前数 30 天（含今天和起点当天）。 */
    private static final int RECENT_DAYS = 30;

    private final DishRepository dishRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderItemRepository salesOrderItemRepository;

    /**
     * 构造方法注入依赖。
     */
    public MenuService(DishRepository dishRepository,
                       SalesOrderRepository salesOrderRepository,
                       SalesOrderItemRepository salesOrderItemRepository) {
        this.dishRepository = dishRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderItemRepository = salesOrderItemRepository;
    }

    /**
     * 店长推荐 + 热销亮点列表（文档 §6.2）。
     */
    @Transactional(readOnly = true)
    public List<MenuHighlightResponse> highlights(Integer limit) {
        int safeLimit = limit == null ? DEFAULT_LIMIT : limit;
        if (safeLimit < 1 || safeLimit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit 必须在 1—" + MAX_LIMIT + " 之间");
        }

        // 先按支付时间限定近 30 个自然日的 PAID 订单，再取这些订单的明细汇总销量。
        // 与日结/报表的口径一致（按 paidAt 的自然日），保证"近期销量"与营业额统计对得上。
        LocalDate startDate = LocalDate.now().minusDays(RECENT_DAYS - 1L);
        LocalDateTime startAt = startDate.atStartOfDay();
        LocalDateTime endBefore = LocalDate.now().plusDays(1).atStartOfDay();
        Map<Long, Integer> quantityByDish = new HashMap<>();
        List<SalesOrder> paidOrders = salesOrderRepository
                .findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus.PAID, startAt, endBefore);
        if (!paidOrders.isEmpty()) {
            List<Long> paidOrderIds = paidOrders.stream().map(SalesOrder::getId).toList();
            for (SalesOrderItem item : salesOrderItemRepository.findByOrderIdIn(paidOrderIds)) {
                // 用 dishId 汇总快照数量；已删除菜品不在当前菜单中，自然被过滤
                quantityByDish.merge(item.getDishId(), item.getQuantity(), Integer::sum);
            }
        }

        return dishRepository.search(null, null, DishStatus.ON_SALE).stream()
                .map(dish -> new MenuHighlightResponse(
                        dish.getId(),
                        dish.getName(),
                        dish.getCategory().getName(),
                        dish.getSalePrice(),
                        dish.getDescription(),
                        dish.getImageUrl(),
                        Boolean.TRUE.equals(dish.getRecommended()),
                        quantityByDish.getOrDefault(dish.getId(), 0)))
                .filter(highlight -> highlight.recommended() || highlight.recentSalesQuantity() > 0)
                .sorted(Comparator.comparing(MenuHighlightResponse::recommended).reversed()
                        .thenComparing(Comparator.comparingInt(MenuHighlightResponse::recentSalesQuantity).reversed())
                        .thenComparing(MenuHighlightResponse::dishId))
                .limit(safeLimit)
                .toList();
    }
}
