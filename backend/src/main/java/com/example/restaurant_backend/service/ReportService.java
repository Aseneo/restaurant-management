package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.CategorySalesResponse;
import com.example.restaurant_backend.dto.DailyRevenueReportResponse;
import com.example.restaurant_backend.dto.DailyRevenueResponse;
import com.example.restaurant_backend.dto.DishSalesResponse;
import com.example.restaurant_backend.dto.MonthlyPaymentSummary;
import com.example.restaurant_backend.dto.MonthlySummaryResponse;
import com.example.restaurant_backend.dto.PaymentBreakdownResponse;
import com.example.restaurant_backend.dto.TopDishResponse;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.PaymentMethod;
import com.example.restaurant_backend.entity.PaymentRecord;
import com.example.restaurant_backend.entity.PaymentStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.SalesOrderItem;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DailySettlementRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.PaymentRecordRepository;
import com.example.restaurant_backend.repository.SalesOrderItemRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 经营报表服务（第4天文档 §8 + 追加开发 §8）：每日营业额、热销菜品与管理员经营统计，全部只读。
 * 统计口径与日结完全一致——"只统计 PAID 订单"，并按"支付时间"落入自然日/自然月：
 * 1. 未结账的 OPEN 订单不代表收入，作废的 VOIDED 订单也不是收入，
 *    它们混进报表会让营业额虚高，因此必须先过滤 PAID 再统计；
 * 2. 金额只使用 BigDecimal 汇总（账目/明细都是两位小数），禁止 double 浮点累加；
 * 3. 菜品名称和价格一律取订单明细快照（dishNameSnapshot/subtotalAmount），
 *    菜谱改名、删除菜品都不影响历史报表的准确性；
 * 4. 报表是只读统计，不保存任何"排行榜表/汇总表"——每次实时计算，
 *    避免缓存表与订单数据不一致；
 * 5. 追加开发 §8 的四类统计（月度汇总/品类/全量菜品/支付方式）同样只统计 PAID，
 *    全部仅限 ADMIN（SecurityConfig 的 /api/v1/reports/** 规则控制）。
 */
@Service
public class ReportService {

    /** top-dishes 默认条数与允许范围（文档 §4.6：默认 10，范围 1—20）。 */
    private static final int DEFAULT_TOP_LIMIT = 10;
    private static final int MAX_TOP_LIMIT = 20;

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderItemRepository salesOrderItemRepository;
    private final AccountEntryRepository accountEntryRepository;
    /** 日结记录：月度汇总统计"该月已日结的营业日数"。 */
    private final DailySettlementRepository dailySettlementRepository;
    /** 支付记录：月度/区间支付方式构成。 */
    private final PaymentRecordRepository paymentRecordRepository;
    /** 菜品表：品类归属与当前菜单（全量菜品分析需要）。 */
    private final DishRepository dishRepository;

    /**
     * 构造方法注入依赖。
     */
    public ReportService(SalesOrderRepository salesOrderRepository,
                         SalesOrderItemRepository salesOrderItemRepository,
                         AccountEntryRepository accountEntryRepository,
                         DailySettlementRepository dailySettlementRepository,
                         PaymentRecordRepository paymentRecordRepository,
                         DishRepository dishRepository) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderItemRepository = salesOrderItemRepository;
        this.accountEntryRepository = accountEntryRepository;
        this.dailySettlementRepository = dailySettlementRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.dishRepository = dishRepository;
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

    /**
     * 月度经营汇总（追加开发 §8.1）：
     * 1. month 固定 yyyy-MM，仅允许查询当前月及历史月份（未来月份无意义，直接 400）；
     * 2. 只统计支付时间落入该自然月的 PAID 订单：原价/优惠/实收从订单汇总，
     *    客单价 averageOrderAmount = paidAmount / paidOrderCount（两位小数）；
     * 3. operatingDayCount：该月至少有一笔已支付订单的营业日数（支付日期去重）；
     *    settledDayCount：该月已经日结的营业日数（查 daily_settlement，不锁定月份、不阻止补录）；
     * 4. paymentBreakdown：三种支付方式都返回一条（无数据补 0.00），按支付记录汇总。
     */
    @Transactional(readOnly = true)
    public MonthlySummaryResponse monthlySummary(String monthText) {
        YearMonth month = parseMonth(monthText);
        if (month.isAfter(YearMonth.now())) {
            throw new IllegalArgumentException("不能查询未来月份的报表：" + month.getYear() + "-"
                    + String.format("%02d", month.getMonthValue()));
        }

        LocalDateTime startAt = month.atDay(1).atStartOfDay();
        LocalDateTime endBefore = month.atEndOfMonth().plusDays(1).atStartOfDay();
        List<SalesOrder> paidOrders = paidOrdersIn(startAt, endBefore);

        int paidOrderCount = paidOrders.size();
        BigDecimal original = sumAmounts(paidOrders.stream().map(SalesOrder::getOriginalAmount));
        BigDecimal discount = sumAmounts(paidOrders.stream().map(SalesOrder::getDiscountAmount));
        BigDecimal paid = sumAmounts(paidOrders.stream().map(SalesOrder::getPaidAmount));
        BigDecimal average = paidOrderCount == 0
                ? BigDecimal.ZERO.setScale(2)
                : paid.divide(BigDecimal.valueOf(paidOrderCount), 2, RoundingMode.HALF_UP);

        long operatingDayCount = paidOrders.stream()
                .map(order -> order.getPaidAt().toLocalDate())
                .distinct()
                .count();
        int settledDayCount = dailySettlementRepository
                .search(month.atDay(1), month.atEndOfMonth())
                .size();

        return new MonthlySummaryResponse(
                month.getYear() + "-" + String.format("%02d", month.getMonthValue()),
                (int) operatingDayCount,
                settledDayCount,
                paidOrderCount,
                original,
                discount,
                paid,
                average,
                monthlyPaymentSummaries(startAt, endBefore)
        );
    }

    /**
     * 品类销售分析（追加开发 §8.2）：
     * 1. 先取区间内 PAID 订单，再按订单明细快照（数量 + 原价小计）统计；
     * 2. 品类归属按"当前菜品表"的 dish.category 映射；历史已删除菜品没有分类可归，
     *    在品类统计中忽略（全量菜品分析 dish-sales 会保留它们，见 §8.3）；
     * 3. originalSalesAmount 是优惠分摊前的原价销售额——字段名即口径，不做品类净收入；
     * 4. quantityShare/amountShare = 该品类数量/金额 ÷ 全部品类合计 × 100（两位小数），
     *    全部为 0 时份额返回 0.00，避免除零。
     */
    @Transactional(readOnly = true)
    public List<CategorySalesResponse> categorySales(LocalDate startDate, LocalDate endDate) {
        validateDateRange(startDate, endDate);

        Map<Long, Dish> dishById = dishRepository.findAll().stream()
                .collect(Collectors.toMap(Dish::getId, dish -> dish));
        Map<Long, Agg> salesByDish = aggregateItemsByDish(paidItemsInRange(startDate, endDate));

        // 按分类汇总（跳过无分类映射的已删除菜品）
        Map<Long, Agg> byCategory = new HashMap<>();
        Map<Long, String> categoryNameById = new HashMap<>();
        for (Map.Entry<Long, Agg> entry : salesByDish.entrySet()) {
            Dish dish = dishById.get(entry.getKey());
            if (dish == null) {
                continue;
            }
            Long categoryId = dish.getCategory().getId();
            categoryNameById.put(categoryId, dish.getCategory().getName());
            Agg agg = byCategory.computeIfAbsent(categoryId, k -> new Agg());
            agg.quantity += entry.getValue().quantity;
            agg.salesAmount = agg.salesAmount.add(entry.getValue().salesAmount);
        }

        int totalQuantity = byCategory.values().stream().mapToInt(a -> a.quantity).sum();
        BigDecimal totalAmount = sumAmounts(byCategory.values().stream().map(a -> a.salesAmount));

        return byCategory.entrySet().stream()
                .sorted(Map.Entry.<Long, Agg>comparingByValue(
                                Comparator.comparingInt((Agg a) -> a.quantity).reversed()
                                        .thenComparing(a -> a.salesAmount, Comparator.reverseOrder()))
                        .thenComparing(Map.Entry::getKey))
                .map(entry -> new CategorySalesResponse(
                        entry.getKey(),
                        categoryNameById.get(entry.getKey()),
                        entry.getValue().quantity,
                        entry.getValue().salesAmount,
                        percent(BigDecimal.valueOf(entry.getValue().quantity), BigDecimal.valueOf(totalQuantity)),
                        percent(entry.getValue().salesAmount, totalAmount)))
                .toList();
    }

    /**
     * 全量菜品销售分析（追加开发 §8.3）：
     * 1. 当前菜单全部菜品（含停售）都返回——零销量也出现（zeroSales=true），供识别滞销；
     * 2. 历史已删除但仍有销量的菜品作为快照结果保留：dishName 取该菜品最近一笔明细的快照名，
     *    dishStatus 返回 "DELETED"（仅报表字符串，不改 DishStatus 枚举），分类字段为 null；
     * 3. 已删除菜品不参与 categoryId 筛选（没有分类可匹配），keyword 用快照名模糊匹配；
     * 4. 排序：销量降序 → 原价销售额降序 → 名称升序；salesRank 为排序后的名次。
     */
    @Transactional(readOnly = true)
    public List<DishSalesResponse> dishSales(LocalDate startDate, LocalDate endDate,
                                             String keyword, Long categoryId) {
        validateDateRange(startDate, endDate);

        Map<Long, DishSalesAgg> aggByDish = new HashMap<>();
        for (SalesOrderItem item : paidItemsInRange(startDate, endDate)) {
            DishSalesAgg agg = aggByDish.computeIfAbsent(item.getDishId(), k -> new DishSalesAgg());
            agg.quantity += item.getQuantity();
            agg.salesAmount = agg.salesAmount.add(item.getSubtotalAmount());
            // 取该菜品最近一笔明细的快照菜名（菜品改名后的最新名称），保证"已删除"行有名字
            if (item.getId() > agg.latestItemId) {
                agg.latestItemId = item.getId();
                agg.latestDishName = item.getDishNameSnapshot();
            }
        }

        // 当前菜单全集：判断"某个 dishId 是否已删除"必须基于全部菜品，而不是筛选后的结果——
        // 否则改名菜品用旧名搜索时，命中不到当前菜单会被误判为 DELETED（审计 #2）。
        Map<Long, Dish> allCurrentDishById = dishRepository.search(null, null, null).stream()
                .collect(Collectors.toMap(Dish::getId, dish -> dish));
        // 筛选后的当前菜单：keyword/categoryId 传递给现有菜品查询（不过滤状态=全部菜单）
        Map<Long, Dish> currentDishById = dishRepository.search(keyword, categoryId, null).stream()
                .collect(Collectors.toMap(Dish::getId, dish -> dish));

        List<DishSalesResponse> rows = new ArrayList<>();
        for (Dish dish : currentDishById.values()) {
            DishSalesAgg agg = aggByDish.get(dish.getId());
            rows.add(new DishSalesResponse(
                    dish.getId(),
                    dish.getName(),
                    dish.getCategory().getId(),
                    dish.getCategory().getName(),
                    agg == null ? 0 : agg.quantity,
                    agg == null ? BigDecimal.ZERO.setScale(2) : agg.salesAmount,
                    0,
                    dish.getStatus().name(),
                    agg == null || agg.quantity == 0));
        }
        // 已删除但仍有销量的菜：不在当前菜单中，按快照保留（keyword 用快照名过滤；categoryId 不匹配则剔除）
        for (Map.Entry<Long, DishSalesAgg> entry : aggByDish.entrySet()) {
            if (allCurrentDishById.containsKey(entry.getKey())) {
                continue;
            }
            DishSalesAgg agg = entry.getValue();
            if (categoryId != null) {
                continue;
            }
            if (keyword != null && !keyword.isBlank()
                    && (agg.latestDishName == null || !agg.latestDishName.contains(keyword.trim()))) {
                continue;
            }
            rows.add(new DishSalesResponse(
                    entry.getKey(),
                    agg.latestDishName,
                    null,
                    null,
                    agg.quantity,
                    agg.salesAmount,
                    0,
                    "DELETED",
                    false));
        }

        rows.sort(Comparator.comparingInt(DishSalesResponse::quantity).reversed()
                .thenComparing(DishSalesResponse::originalSalesAmount, Comparator.reverseOrder())
                .thenComparing(DishSalesResponse::dishName));
        for (int i = 0; i < rows.size(); i++) {
            rows.set(i, new DishSalesResponse(
                    rows.get(i).dishId(),
                    rows.get(i).dishName(),
                    rows.get(i).categoryId(),
                    rows.get(i).categoryName(),
                    rows.get(i).quantity(),
                    rows.get(i).originalSalesAmount(),
                    i + 1,
                    rows.get(i).dishStatus(),
                    rows.get(i).zeroSales()));
        }
        return rows;
    }

    /**
     * 支付方式构成（追加开发 §8.4）：
     * 三种模拟支付方式都返回一条（无数据补 0），便于前端稳定绘图；
     * orderCount 按支付记录条数（一单一笔），amount 为支付记录实收金额；
     * orderShare/amountShare 为订单数/金额占比（两位小数），全部为 0 时返回 0.00。
     */
    @Transactional(readOnly = true)
    public List<PaymentBreakdownResponse> paymentBreakdown(LocalDate startDate, LocalDate endDate) {
        validateDateRange(startDate, endDate);
        List<PaymentRecord> payments = paymentRecordRepository
                .findByPaymentStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(
                        PaymentStatus.SUCCESS, startDate.atStartOfDay(), endDate.plusDays(1).atStartOfDay());

        Map<PaymentMethod, PaymentAgg> byMethod = new HashMap<>();
        for (PaymentRecord payment : payments) {
            PaymentAgg agg = byMethod.computeIfAbsent(payment.getPaymentMethod(), k -> new PaymentAgg());
            agg.count++;
            agg.amount = agg.amount.add(payment.getPaymentAmount());
        }

        int totalCount = byMethod.values().stream().mapToInt(a -> a.count).sum();
        BigDecimal totalAmount = sumAmounts(byMethod.values().stream().map(a -> a.amount));

        return Arrays.stream(PaymentMethod.values())
                .map(method -> {
                    PaymentAgg agg = byMethod.getOrDefault(method, new PaymentAgg());
                    return new PaymentBreakdownResponse(
                            method,
                            agg.count,
                            agg.amount,
                            percent(BigDecimal.valueOf(agg.count), BigDecimal.valueOf(totalCount)),
                            percent(agg.amount, totalAmount));
                })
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

    /** 全量菜品聚合器：数量、原价销售额与"最近一笔明细的快照菜名"。 */
    private static final class DishSalesAgg {
        private int quantity;
        private BigDecimal salesAmount = new BigDecimal("0.00");
        private Long latestItemId = 0L;
        private String latestDishName;
    }

    /** 支付方式聚合器：笔数 + 金额。 */
    private static final class PaymentAgg {
        private int count;
        private BigDecimal amount = new BigDecimal("0.00");
    }

    /** 解析 yyyy-MM 月份；格式非法统一转成带中文提示的 400。 */
    private YearMonth parseMonth(String monthText) {
        if (monthText == null || monthText.isBlank()) {
            throw new IllegalArgumentException("月份不能为空");
        }
        try {
            return YearMonth.parse(monthText.trim(), DateTimeFormatter.ofPattern("yyyy-MM"));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("月份格式必须为 yyyy-MM（例如 2026-09）：" + monthText);
        }
    }

    /** 查询支付时间落在 [startAt, endBefore) 的 PAID 订单（月度/区间统计共用）。 */
    private List<SalesOrder> paidOrdersIn(LocalDateTime startAt, LocalDateTime endBefore) {
        return salesOrderRepository
                .findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus.PAID, startAt, endBefore);
    }

    /** 查询日期范围内 PAID 订单的明细（先订单后明细，绝不让未结账订单混入）。 */
    private List<SalesOrderItem> paidItemsInRange(LocalDate startDate, LocalDate endDate) {
        List<SalesOrder> orders = paidOrdersIn(startDate.atStartOfDay(), endDate.plusDays(1).atStartOfDay());
        if (orders.isEmpty()) {
            return List.of();
        }
        return salesOrderItemRepository.findByOrderIdIn(orders.stream().map(SalesOrder::getId).toList());
    }

    /** 按 dishId 汇总明细的数量与原价小计（品类/菜品分析共用）。 */
    private Map<Long, Agg> aggregateItemsByDish(List<SalesOrderItem> items) {
        Map<Long, Agg> byDish = new HashMap<>();
        for (SalesOrderItem item : items) {
            Agg agg = byDish.computeIfAbsent(item.getDishId(), k -> new Agg());
            agg.quantity += item.getQuantity();
            agg.salesAmount = agg.salesAmount.add(item.getSubtotalAmount());
        }
        return byDish;
    }

    /** BigDecimal 汇总，以 0.00 起步。 */
    private BigDecimal sumAmounts(java.util.stream.Stream<BigDecimal> values) {
        return values.reduce(new BigDecimal("0.00"), BigDecimal::add);
    }

    /** 百分比（×100，保留两位小数）；总数为 0 时返回 0.00，避免除零。 */
    private BigDecimal percent(BigDecimal part, BigDecimal total) {
        if (total.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return part.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
    }

    /** 月度支付方式小计：三种方式都返回（无数据补 0.00）。 */
    private List<MonthlyPaymentSummary> monthlyPaymentSummaries(LocalDateTime startAt, LocalDateTime endBefore) {
        List<PaymentRecord> payments = paymentRecordRepository
                .findByPaymentStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(PaymentStatus.SUCCESS, startAt, endBefore);
        Map<PaymentMethod, PaymentAgg> byMethod = new HashMap<>();
        for (PaymentRecord payment : payments) {
            PaymentAgg agg = byMethod.computeIfAbsent(payment.getPaymentMethod(), k -> new PaymentAgg());
            agg.count++;
            agg.amount = agg.amount.add(payment.getPaymentAmount());
        }
        return Arrays.stream(PaymentMethod.values())
                .map(method -> {
                    PaymentAgg agg = byMethod.getOrDefault(method, new PaymentAgg());
                    return new MonthlyPaymentSummary(method, agg.count, agg.amount);
                })
                .toList();
    }
}
