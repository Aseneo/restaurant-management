package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.DailyRevenueReportResponse;
import com.example.restaurant_backend.dto.DailyRevenueResponse;
import com.example.restaurant_backend.dto.TopDishResponse;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.SalesOrderItem;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.SalesOrderItemRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 经营报表服务（第4天文档 §8）：每日营业额与热销菜品统计，全部只读。
 * 统计口径与日结完全一致——"只统计 PAID 订单"，并按"支付时间"落入自然日：
 * 1. 未结账的 OPEN 订单不代表收入，作废的 VOIDED 订单也不是收入，
 *    它们混进报表会让营业额虚高，因此必须先过滤 PAID 再统计；
 * 2. 金额只使用 BigDecimal 汇总（账目/明细都是两位小数），禁止 double 浮点累加；
 * 3. 菜品名称和价格一律取订单明细快照（dishNameSnapshot/subtotalAmount），
 *    菜谱改名、删除菜品都不影响历史报表的准确性；
 * 4. 报表是只读统计，不保存任何"排行榜表/汇总表"——每次实时计算，
 *    避免缓存表与订单数据不一致。
 */
@Service
public class ReportService {

    /** top-dishes 默认条数与允许范围（文档 §4.6：默认 10，范围 1—20）。 */
    private static final int DEFAULT_TOP_LIMIT = 10;
    private static final int MAX_TOP_LIMIT = 20;

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderItemRepository salesOrderItemRepository;
    private final AccountEntryRepository accountEntryRepository;

    /**
     * 构造方法注入依赖。
     */
    public ReportService(SalesOrderRepository salesOrderRepository,
                         SalesOrderItemRepository salesOrderItemRepository,
                         AccountEntryRepository accountEntryRepository) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderItemRepository = salesOrderItemRepository;
        this.accountEntryRepository = accountEntryRepository;
    }

    /**
     * 每日营业额报表（文档 §4.5）：
     * 1. startDate/endDate 必填、不能倒置（倒置返回 400）；
     * 2. 金额来源优先使用收入账目（businessDate + amount），代表实际入账；
     *    订单数来自同日 PAID 订单（按支付时间统计，与日结口径一致）；
     * 3. 范围内每天一条记录，没有收入的日期补 0.
     *    （金额用 BigDecimal.ZERO.setScale(2)，保证 JSON 里是 0.00 而不是没有小数位）；
     * 4. totalPaidOrderCount/totalPaidAmount 由后端汇总，前端直接展示，不得自行计算。
     */
    @Transactional(readOnly = true)
    public DailyRevenueReportResponse dailyRevenue(LocalDate startDate, LocalDate endDate) {
        validateDateRange(startDate, endDate);

        LocalDateTime startAt = startDate.atStartOfDay();
        LocalDateTime endBefore = endDate.plusDays(1).atStartOfDay();

        // 区间内 PAID 订单（一次查询，按支付时间过滤），按支付日期分组计数
        List<SalesOrder> paidOrders = salesOrderRepository
                .findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus.PAID, startAt, endBefore);
        Map<LocalDate, Long> countByDate = paidOrders.stream()
                .collect(Collectors.groupingBy(order -> order.getPaidAt().toLocalDate(), Collectors.counting()));

        // 区间内收入账目（一次查询），按营业日期分组累加金额
        Map<LocalDate, BigDecimal> amountByDate = new HashMap<>();
        for (AccountEntry entry : accountEntryRepository.findByBusinessDateBetween(startDate, endDate)) {
            amountByDate.merge(entry.getBusinessDate(), entry.getAmount(), BigDecimal::add);
        }

        // 遍历日期区间补全"没有收入的日期"，保证图表逐日连续
        List<DailyRevenueResponse> records = new ArrayList<>();
        for (LocalDate day = startDate; !day.isAfter(endDate); day = day.plusDays(1)) {
            long count = countByDate.getOrDefault(day, 0L);
            BigDecimal amount = amountByDate.getOrDefault(day, BigDecimal.ZERO.setScale(2));
            records.add(new DailyRevenueResponse(day, (int) count, amount));
        }

        int totalCount = records.stream().mapToInt(DailyRevenueResponse::paidOrderCount).sum();
        BigDecimal totalAmount = records.stream()
                .map(DailyRevenueResponse::paidAmount)
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
        return new DailyRevenueReportResponse(startDate, endDate, totalCount, totalAmount, records);
    }

    /**
     * 热销菜品 Top N（文档 §4.6）：
     * 1. 只统计日期范围内 PAID 订单的明细——先查 PAID 订单 ID，再查这些订单的明细，
     *    避免 OPEN/VOIDED 订单混入（常见错误 §12）；
     * 2. 按 dishId + 菜名快照分组，汇总销售数量与明细小计合计（优惠前原价销售额）；
     * 3. 排序：销售数量降序，数量相同按销售额降序；截取 limit（默认 10，范围 1—20，越界 400）；
     * 4. 菜名取快照：删除菜品后报表仍显示原菜名与金额，不关联当前 dish 表。
     */
    @Transactional(readOnly = true)
    public List<TopDishResponse> topDishes(LocalDate startDate, LocalDate endDate, Integer limit) {
        validateDateRange(startDate, endDate);
        int safeLimit = limit == null ? DEFAULT_TOP_LIMIT : limit;
        if (safeLimit < 1 || safeLimit > MAX_TOP_LIMIT) {
            throw new IllegalArgumentException("limit 必须在 1—" + MAX_TOP_LIMIT + " 之间");
        }

        LocalDateTime startAt = startDate.atStartOfDay();
        LocalDateTime endBefore = endDate.plusDays(1).atStartOfDay();
        List<SalesOrder> paidOrders = salesOrderRepository
                .findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus.PAID, startAt, endBefore);
        if (paidOrders.isEmpty()) {
            return List.of();
        }
        List<Long> paidOrderIds = paidOrders.stream().map(SalesOrder::getId).toList();
        List<SalesOrderItem> items = salesOrderItemRepository.findByOrderIdIn(paidOrderIds);

        // 按 dishId + 菜名快照分组：同一道菜改名后在两个不同订单里快照不同，必须连同菜名一起分组
        Map<DishKey, Agg> aggByDish = new HashMap<>();
        for (SalesOrderItem item : items) {
            Agg agg = aggByDish.computeIfAbsent(
                    new DishKey(item.getDishId(), item.getDishNameSnapshot()), k -> new Agg());
            agg.quantity += item.getQuantity();
            agg.salesAmount = agg.salesAmount.add(item.getSubtotalAmount());
        }

        // 排序：数量降序 → 销售额降序（BigDecimal 用 compareTo 语义比较）
        return aggByDish.entrySet().stream()
                .sorted(Map.Entry.<DishKey, Agg>comparingByValue(
                                Comparator.comparingInt((Agg a) -> a.quantity).reversed()
                                        .thenComparing(a -> a.salesAmount, Comparator.reverseOrder()))
                        .thenComparing(entry -> entry.getKey().dishId))
                .limit(safeLimit)
                .map(entry -> new TopDishResponse(
                        entry.getKey().dishId,
                        entry.getKey().dishName,
                        entry.getValue().quantity,
                        entry.getValue().salesAmount))
                .toList();
    }

    /** 日期必填、倒置校验（两个接口共用）。 */
    private void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("开始日期和结束日期不能为空");
        }
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("开始日期不能晚于结束日期");
        }
    }

    /** 分组键：dishId + 菜名快照。 */
    private record DishKey(Long dishId, String dishName) {
    }

    /** 可变聚合器：数量累加、金额累加。 */
    private static final class Agg {
        private int quantity;
        private BigDecimal salesAmount = new BigDecimal("0.00");
    }
}
