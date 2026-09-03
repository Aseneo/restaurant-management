package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.SettlementResponse;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.DailySettlement;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.PaymentRecord;
import com.example.restaurant_backend.entity.PaymentStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DailySettlementRepository;
import com.example.restaurant_backend.repository.PaymentRecordRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

/**
 * 日结服务（第4天文档 §7）：生成与查询日结记录。
 * 核心业务规则（为什么必须全部在后端做）：
 * 1. 前端只提交营业日期。订单数、金额全部由后端按当日订单/支付记录/收入账目重算，
 *    前端提交的数值一律忽略，否则"日结"就变成了"前端说多少就是多少"的假账本；
 * 2. 同一营业日只能日结一次：Service 先查（明确 400 提示），数据库唯一约束兜底并发（409）；
 * 3. 订单实收合计、成功支付记录合计、收入账目合计三者必须完全一致——
 *    三者分别来自订单表、支付表、账目表，任何一笔结账出错都会让它们对不上，
 *    不一致的日结一旦落库会掩盖真实差错，因此一律拒绝并给出清楚错误；
 * 4. 日结成功后当天不能再结账（拦截在 OrderService.checkout），防止日结结果失效。
 * 金额运算全部使用 BigDecimal（两位小数），禁止 double。
 */
@Service
public class SettlementService {

    private final DailySettlementRepository dailySettlementRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final AccountEntryRepository accountEntryRepository;

    /**
     * 构造方法注入依赖。
     */
    public SettlementService(DailySettlementRepository dailySettlementRepository,
                             SalesOrderRepository salesOrderRepository,
                             PaymentRecordRepository paymentRecordRepository,
                             AccountEntryRepository accountEntryRepository) {
        this.dailySettlementRepository = dailySettlementRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.accountEntryRepository = accountEntryRepository;
    }

    /**
     * 生成某营业日的日结（文档 §4.4 规则），整个方法在一个事务内完成：
     * 1. 校验营业日期非空、不是未来日期；
     * 2. 校验该日还未日结（重复日结拒绝）；
     * 3. 按"支付时间"查当日 PAID 订单（[当日00:00, 次日00:00)），为空则拒绝——
     *    没有已支付订单说明该日没有真实收入，日结没有任何意义；
     * 4. 按"作废时间"查当日 VOIDED 订单，作废金额取作废前保存的原价；
     * 5. BigDecimal 汇总原价/优惠/应收/实收/作废金额；
     * 6. 汇总同日成功支付记录与收入账目；
     * 7. 三方实收金额完全一致才保存日结；任一不一致抛异常，整个事务回滚（不落库）；
     * 8. 保存并返回 DTO。
     * 说明：PAID/VOIDED 订单按"支付/作废时间"统计而不是"开台时间"——
     * 日结代表这一天实际发生的资金结果，跨天开台的订单应计入其实际支付日。
     */
    @Transactional
    public SettlementResponse generateSettlement(LocalDate businessDate) {
        if (businessDate == null) {
            throw new IllegalArgumentException("营业日期不能为空");
        }
        LocalDate today = LocalDate.now();
        if (businessDate.isAfter(today)) {
            throw new IllegalArgumentException("营业日期不能是未来日期：" + businessDate);
        }
        if (dailySettlementRepository.existsByBusinessDate(businessDate)) {
            throw new IllegalArgumentException("营业日期 " + businessDate + " 已经日结，不能重复生成");
        }

        // 自然日半开区间：结束日期用 plusDays(1)，结束日当天中午结账的订单不能漏掉（常见错误 §12）
        LocalDateTime dayStart = businessDate.atStartOfDay();
        LocalDateTime nextDayStart = businessDate.plusDays(1).atStartOfDay();

        List<SalesOrder> paidOrders = salesOrderRepository
                .findByStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(OrderStatus.PAID, dayStart, nextDayStart);
        if (paidOrders.isEmpty()) {
            throw new IllegalArgumentException("营业日期 " + businessDate + " 没有已支付订单，不能日结");
        }
        List<SalesOrder> voidedOrders = salesOrderRepository
                .findByStatusAndVoidedAtGreaterThanEqualAndVoidedAtLessThan(OrderStatus.VOIDED, dayStart, nextDayStart);

        // 金额全部来自已保存的订单金额（数值先后由结账时的后端重算保证，这里只做汇总）
        BigDecimal original = sum(paidOrders.stream().map(SalesOrder::getOriginalAmount));
        BigDecimal discount = sum(paidOrders.stream().map(SalesOrder::getDiscountAmount));
        BigDecimal receivable = sum(paidOrders.stream().map(SalesOrder::getReceivableAmount));
        BigDecimal paid = sum(paidOrders.stream().map(SalesOrder::getPaidAmount));
        BigDecimal voidedAmount = sum(voidedOrders.stream().map(SalesOrder::getOriginalAmount));

        // 支付记录：同日、支付成功（本系统固定 SUCCESS，但条件仍要显式写，防止未来状态扩展）
        List<PaymentRecord> payments = paymentRecordRepository
                .findByPaymentStatusAndPaidAtGreaterThanEqualAndPaidAtLessThan(PaymentStatus.SUCCESS, dayStart, nextDayStart);
        BigDecimal paymentSum = sum(payments.stream().map(PaymentRecord::getPaymentAmount));
        // 收入账目：按营业日期（结账时写入，等于支付日期）
        List<AccountEntry> entries = accountEntryRepository.findByBusinessDate(businessDate);
        BigDecimal entrySum = sum(entries.stream().map(AccountEntry::getAmount));

        // 三方一致性校验：订单实收、支付记录、收入账目。用 compareTo 而不是 equals，
        // 避免 scale 不同（20 与 20.00）被误判为不等（常见错误 §12）。
        if (paid.compareTo(paymentSum) != 0) {
            throw new IllegalArgumentException("日结失败：订单实收合计 " + paid.toPlainString()
                    + " 与支付记录合计 " + paymentSum.toPlainString() + " 不一致，请核实后再日结");
        }
        if (paid.compareTo(entrySum) != 0) {
            throw new IllegalArgumentException("日结失败：订单实收合计 " + paid.toPlainString()
                    + " 与收入账目合计 " + entrySum.toPlainString() + " 不一致，请核实后再日结");
        }

        DailySettlement settlement = new DailySettlement();
        settlement.setBusinessDate(businessDate);
        settlement.setPaidOrderCount(paidOrders.size());
        settlement.setVoidedOrderCount(voidedOrders.size());
        settlement.setOriginalAmount(original);
        settlement.setDiscountAmount(discount);
        settlement.setReceivableAmount(receivable);
        settlement.setPaidAmount(paid);
        settlement.setVoidedAmount(voidedAmount);
        settlement.setConfirmedAt(LocalDateTime.now());
        return toResponse(dailySettlementRepository.save(settlement));
    }

    /**
     * 历史日结条件查询（文档 §4.4 GET /settlements）：
     * startDate/endDate 均可选，包含首尾营业日期，结果按营业日期倒序；
     * 开始晚于结束返回 400（防止参数传反返回误导性空列表）。
     */
    @Transactional(readOnly = true)
    public List<SettlementResponse> listSettlements(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("开始日期不能晚于结束日期");
        }
        return dailySettlementRepository.search(startDate, endDate).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * BigDecimal 汇总：以 0.00 起步累加，避免 null 元素（金额列都非空，这里仍做防御）。
     */
    private BigDecimal sum(Stream<BigDecimal> values) {
        return values.reduce(new BigDecimal("0.00"), BigDecimal::add);
    }

    /**
     * 实体转响应 DTO（字段与合同完全一致）。
     */
    private SettlementResponse toResponse(DailySettlement settlement) {
        return new SettlementResponse(
                settlement.getId(),
                settlement.getBusinessDate(),
                settlement.getPaidOrderCount(),
                settlement.getVoidedOrderCount(),
                settlement.getOriginalAmount(),
                settlement.getDiscountAmount(),
                settlement.getReceivableAmount(),
                settlement.getPaidAmount(),
                settlement.getVoidedAmount(),
                settlement.getConfirmedAt()
        );
    }
}
