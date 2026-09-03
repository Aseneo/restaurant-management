package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.CheckoutRequest;
import com.example.restaurant_backend.dto.OpenOrderRequest;
import com.example.restaurant_backend.dto.OrderItemRequest;
import com.example.restaurant_backend.dto.OrderResponse;
import com.example.restaurant_backend.dto.OrderSummaryResponse;
import com.example.restaurant_backend.dto.SubmitOrderItemRequest;
import com.example.restaurant_backend.dto.SubmitOrderRequest;
import com.example.restaurant_backend.dto.VoidOrderRequest;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.AccountEntryType;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.DiscountType;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.PaymentMethod;
import com.example.restaurant_backend.entity.PaymentRecord;
import com.example.restaurant_backend.entity.PaymentStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.SalesOrderItem;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DailySettlementRepository;
import com.example.restaurant_backend.repository.DiningTableRepository;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单服务：按第3天进度逐步实现——上午“开台与查询”、下午第一阶段“明细与金额重算”、
 * 下午第二阶段“结账与作废”。业务规则集中在这里，不是框架自动完成：
 * 1. 开台是“建订单 + 改餐桌状态”的同一业务操作，必须在一个事务里完成，
 *    否则会出现“餐桌已占用但订单不存在”或反之的半成品状态；
 * 2. 订单号必须唯一且对人可读，同一天按序号递增；
 * 3. 金额只相信数据库：明细单价/菜名从菜品表读取并做快照，小计、原价由后端 BigDecimal 重算，
 *    前端提交的金额一律忽略；
 * 4. 明细增删改只对 OPEN 订单有效，PAID/VOIDED 是终态，一律拒绝修改；
 * 5. 结账是“订单 + 支付记录 + 收入账目 + 餐桌”四个动作的同一事务，全部成功或全部回滚；
 *    作废同理（订单 + 餐桌），避免账目与订单、餐桌状态对不上；
 * 6. 订单响应统一由 toResponse 组装，保证各接口返回字段结构与 §4.2 合同完全一致。
 */
@Service
public class OrderService {

    /** 订单号前缀，例如 SO202609020001：SO + 营业日期(YYYYMMDD) + 4 位当日序号。 */
    private static final String ORDER_NO_PREFIX = "SO";

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderItemRepository salesOrderItemRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final AccountEntryRepository accountEntryRepository;
    /** 日结记录：结账前检查"当天已经日结则拒绝结账"，保证日结结果不被后续结账破坏。 */
    private final DailySettlementRepository dailySettlementRepository;
    private final DiningTableRepository diningTableRepository;
    /** 菜品数据访问：点菜时读取在售菜品并快照菜名与单价，保证金额可信。 */
    private final DishRepository dishRepository;

    /**
     * 构造方法注入依赖（与 BasicDataService 同风格），便于单测直接 new 并传入 Mock。
     */
    public OrderService(SalesOrderRepository salesOrderRepository,
                        SalesOrderItemRepository salesOrderItemRepository,
                        PaymentRecordRepository paymentRecordRepository,
                        AccountEntryRepository accountEntryRepository,
                        DailySettlementRepository dailySettlementRepository,
                        DiningTableRepository diningTableRepository,
                        DishRepository dishRepository) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderItemRepository = salesOrderItemRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.accountEntryRepository = accountEntryRepository;
        this.dailySettlementRepository = dailySettlementRepository;
        this.diningTableRepository = diningTableRepository;
        this.dishRepository = dishRepository;
    }

    /**
     * 开台：创建 OPEN 订单并把餐桌改为 DINING。
     * 前置条件（任一不满足则拒绝，不留下半成品）：
     * 1. 餐桌必须存在（否则 404）；
     * 2. 该餐桌不能已有 OPEN 订单（防止同桌重复开台产生两张未结账订单）；
     * 3. 餐桌必须为 IDLE（DINING 表示已有就餐流程，不能再次开台）。
     * 流程：生成唯一订单号 → 保存 OPEN 订单（金额全 0）→ 餐桌改为 DINING。
     * 事务说明：@Transactional 使得“保存订单”与“保存餐桌”要么同时成功要么同时回滚，
     * 任何一步抛异常都不会留下“餐桌已占用但订单不存在”的状态。
     */
    @Transactional
    public OrderResponse openOrder(OpenOrderRequest request) {
        Long tableId = request.tableId();

        // 必须先锁定餐桌行，再执行后续检查。两个并发开台请求会在这里排队：
        // 第一个请求提交并把餐桌改为 DINING 后，第二个请求才能继续，因此不会同时创建两张 OPEN 订单。
        DiningTable table = diningTableRepository.findByIdForUpdate(tableId)
                .orElseThrow(() -> new ResourceNotFoundException("餐桌不存在：" + tableId));

        // 锁内同时检查订单与餐桌状态：订单检查提供更明确的“已有未结账订单”提示，
        // 状态检查负责拦截其他不一致或正在使用的餐桌。
        salesOrderRepository.findByTableIdAndStatus(tableId, OrderStatus.OPEN)
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("该餐桌已有未结账订单，请先结账或作废");
                });
        if (table.getStatus() != TableStatus.IDLE) {
            throw new IllegalArgumentException("餐桌 " + table.getTableNo() + " 正在使用中，无法开台");
        }
        // 追加开发 §7.2：停用（enabled=false，维修/不再使用）的桌台不能开台；
        // null 视为启用（旧数据兼容），只有显式 false 才拦截。
        if (Boolean.FALSE.equals(table.getEnabled())) {
            throw new IllegalArgumentException("餐桌 " + table.getTableNo() + " 已停用，不能开台");
        }

        SalesOrder order = new SalesOrder();
        order.setOrderNo(generateOrderNo());
        order.setTableId(tableId);
        order.setStatus(OrderStatus.OPEN);
        // 新开订单金额全部为 0，仅占位：真正金额由后面“明细增删改/结账”接口重算，后端绝不相信前端传的金额。
        // 用字符串构造"0.00"而非 BigDecimal.ZERO，保证落库就是 DECIMAL(10,2) 的两位小数，
        // 避免开台响应显示 0、刷新后变成 0.00 这类前后不一致的观感。
        order.setOriginalAmount(new BigDecimal("0.00"));
        order.setDiscountAmount(new BigDecimal("0.00"));
        order.setReceivableAmount(new BigDecimal("0.00"));
        order.setPaidAmount(new BigDecimal("0.00"));
        order.setOpenedAt(LocalDateTime.now());
        salesOrderRepository.save(order);

        table.setStatus(TableStatus.DINING);
        diningTableRepository.save(table);

        // 新开订单还没有明细、支付和账目，按合同返回空列表和 null
        return toResponse(order, table, List.of(), null, null);
    }

    /**
     * 整单提交（追加开发文档 §5）：顾客选好餐桌和菜品后一次性提交，创建 OPEN 待支付订单并占用餐桌。
     * 为什么必须在一个事务里：订单头、订单明细、餐桌状态三处一起写入，
     * 任何一步失败都要整体回滚，否则会留下"空订单/孤立明细/餐桌被占用却没有订单"的半成品状态。
     * 固定规则（文档 §5.2）：
     * 1. 餐桌必须存在且状态为 IDLE（不存在 404；占用中 400）；
     * 2. 用悲观锁先锁餐桌行：两个并发提交在同一张桌会排队，保证最多创建一张 OPEN 订单；
     * 3. 同桌不能已有第二张 OPEN 订单；
     * 4. items 至少一项（空购物车没有提交意义，Bean Validation 已拦，这里再防御一次）；
     * 5. 每项菜品必须存在且在售（不存在 404；停售 400），数量 1—99；
     * 6. 同一菜品重复出现时合并数量，合并后仍不得超过 99（与旧点菜接口的合并规则一致）；
     * 7. 菜名/单价从数据库菜品表读取并保存快照，小计由后端 BigDecimal 计算——
     *    DTO 里根本没有金额字段，前端提交的金额会被 Spring 丢弃，无法伪造价格；
     * 8. 创建 OPEN 订单：原价=明细小计合计、应收=原价、优惠/实收保持 0.00（OPEN 阶段规则不变），
     *    餐桌改为 DINING；
     * 9. 返回完整 OrderResponse，前端可直接显示预结清单。
     * 说明：桌台"启用/停用"（enabled 字段）在追加开发文档第三优先级加入，本轮提交只检查 IDLE。
     */
    @Transactional
    public OrderResponse submitOrder(SubmitOrderRequest request) {
        Long tableId = request.tableId();
        if (tableId == null) {
            throw new IllegalArgumentException("餐桌不能为空");
        }

        // 与 openOrder 相同的悲观锁：并发提交在同一张桌上会在此排队，天然避免并发重复下单
        DiningTable table = diningTableRepository.findByIdForUpdate(tableId)
                .orElseThrow(() -> new ResourceNotFoundException("餐桌不存在：" + tableId));
        salesOrderRepository.findByTableIdAndStatus(tableId, OrderStatus.OPEN)
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("该餐桌已有未结账订单，请先结账或作废");
                });
        if (table.getStatus() != TableStatus.IDLE) {
            throw new IllegalArgumentException("餐桌 " + table.getTableNo() + " 正在使用中，无法下单");
        }
        // 追加开发 §7.2：停用餐桌同样不能整单提交（null 视为启用，只有显式 false 才拦截）
        if (Boolean.FALSE.equals(table.getEnabled())) {
            throw new IllegalArgumentException("餐桌 " + table.getTableNo() + " 已停用，不能下单");
        }

        List<SubmitOrderItemRequest> items = request.items();
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("订单明细不能为空");
        }

        // 先整体校验并合并同菜：任何一项不合法都在创建订单之前抛出，
        // 避免先落订单后写明细时失败，出现"订单已建但明细不完整"的脏数据。
        Map<Long, MergedSubmitItem> merged = new LinkedHashMap<>();
        for (SubmitOrderItemRequest item : items) {
            if (item.dishId() == null) {
                throw new IllegalArgumentException("菜品不能为空");
            }
            Dish dish = dishRepository.findById(item.dishId())
                    .orElseThrow(() -> new ResourceNotFoundException("菜品不存在：" + item.dishId()));
            if (dish.getStatus() != DishStatus.ON_SALE) {
                throw new IllegalArgumentException("菜品「" + dish.getName() + "」已停售，不能加入新订单");
            }
            Integer quantity = item.quantity();
            if (quantity == null || quantity < 1 || quantity > 99) {
                throw new IllegalArgumentException("数量必须为 1—99");
            }
            MergedSubmitItem mergedItem = merged.computeIfAbsent(dish.getId(), k -> new MergedSubmitItem());
            mergedItem.dish = dish;
            mergedItem.quantity += quantity;
            if (mergedItem.quantity > 99) {
                throw new IllegalArgumentException("菜品「" + dish.getName() + "」数量合计最多 99，请分开处理");
            }
            // 同菜出现多次时，备注取第一个非空值；空字符串/纯空格视为无备注
            String remark = cleanRemark(item.remark());
            if (mergedItem.remark == null && remark != null) {
                mergedItem.remark = remark;
            }
        }

        SalesOrder order = new SalesOrder();
        order.setOrderNo(generateOrderNo());
        order.setTableId(tableId);
        order.setStatus(OrderStatus.OPEN);
        // 先按 OPEN 阶段规则写入 0：真正的原价在下面用明细小计重算后回写
        order.setOriginalAmount(new BigDecimal("0.00"));
        order.setDiscountAmount(new BigDecimal("0.00"));
        order.setReceivableAmount(new BigDecimal("0.00"));
        order.setPaidAmount(new BigDecimal("0.00"));
        order.setOpenedAt(LocalDateTime.now());
        salesOrderRepository.save(order);

        // 按合并结果写入明细（快照菜名/单价/小计），并同步累加原价
        BigDecimal original = new BigDecimal("0.00");
        List<SalesOrderItem> orderItems = new ArrayList<>();
        for (MergedSubmitItem mergedItem : merged.values()) {
            SalesOrderItem item = new SalesOrderItem();
            item.setOrderId(order.getId());
            item.setDishId(mergedItem.dish.getId());
            item.setDishNameSnapshot(mergedItem.dish.getName());
            item.setUnitPrice(mergedItem.dish.getSalePrice());
            item.setQuantity(mergedItem.quantity);
            item.setSubtotalAmount(calcSubtotal(mergedItem.dish.getSalePrice(), mergedItem.quantity));
            item.setRemark(mergedItem.remark);
            salesOrderItemRepository.save(item);
            orderItems.add(item);
            original = original.add(item.getSubtotalAmount());
        }

        // 回写订单金额：原价=明细小计合计、应收=原价；优惠/实收保持 0.00（OPEN 阶段规则）
        order.setOriginalAmount(original);
        order.setReceivableAmount(original);
        salesOrderRepository.save(order);

        table.setStatus(TableStatus.DINING);
        diningTableRepository.save(table);

        return toResponse(order, table, orderItems, null, null);
    }

    /**
     * 整单提交时同菜合并的中间对象：同一道菜在订单里只占一行。
     * dish 保存打开的菜品实体（取名称/价格快照用），quantity 累计，remark 取首个非空。
     */
    private static final class MergedSubmitItem {
        private Dish dish;
        private int quantity;
        private String remark;
    }

    /**
     * 添加订单明细（点菜）。
     * 前置条件（任一不满足则拒绝）：
     * 1. 订单必须存在且为 OPEN（已结账/已作废订单不能再点菜）；
     * 2. 菜品必须存在且在售（停售菜品不能加入新订单）；
     * 3. 数量 1—99 由 Bean Validation 保证。
     * 特殊规则——同菜合并：订单中已有相同 dishId 的明细时不创建新行，
     * 而是增加原数量（合并后仍不得超过 99），保证同一道菜只占一行；
     * 合并时本次提交了备注则更新，未提交（null）则保留原备注。
     * 菜名和单价从数据库菜品表读取并保存快照：之后改价/改名不影响本订单。
     * 完成后重算订单金额并返回完整订单。
     */
    @Transactional
    public OrderResponse addItem(Long orderId, OrderItemRequest request) {
        SalesOrder order = getOpenOrderOrThrow(orderId);
        if (request.dishId() == null) {
            throw new IllegalArgumentException("菜品不能为空");
        }
        Dish dish = dishRepository.findById(request.dishId())
                .orElseThrow(() -> new ResourceNotFoundException("菜品不存在：" + request.dishId()));
        if (dish.getStatus() != DishStatus.ON_SALE) {
            throw new IllegalArgumentException("菜品「" + dish.getName() + "」已停售，不能加入新订单");
        }

        // 同菜合并：先查本订单是否已有相同菜品，有则累加数量，而不是生成重复行
        String remark = cleanRemark(request.remark());
        List<SalesOrderItem> existing = salesOrderItemRepository.findByOrderIdAndDishId(orderId, request.dishId());
        if (!existing.isEmpty()) {
            SalesOrderItem item = existing.get(0);
            int newQuantity = item.getQuantity() + request.quantity();
            if (newQuantity > 99) {
                throw new IllegalArgumentException("菜品「" + dish.getName() + "」数量合计最多 99，请分开处理");
            }
            item.setQuantity(newQuantity);
            item.setSubtotalAmount(calcSubtotal(item.getUnitPrice(), newQuantity));
            if (remark != null) {
                item.setRemark(remark);
            }
            salesOrderItemRepository.save(item);
        } else {
            SalesOrderItem item = new SalesOrderItem();
            item.setOrderId(orderId);
            item.setDishId(dish.getId());
            // 快照：下单时的菜名与单价，后续菜谱改名调价都不影响历史订单展示与金额
            item.setDishNameSnapshot(dish.getName());
            item.setUnitPrice(dish.getSalePrice());
            item.setQuantity(request.quantity());
            item.setSubtotalAmount(calcSubtotal(dish.getSalePrice(), request.quantity()));
            item.setRemark(remark);
            salesOrderItemRepository.save(item);
        }
        recalculateAmounts(order);
        return buildFullResponse(order);
    }

    /**
     * 修改订单明细（数量/备注）。
     * 前置条件：订单必须存在且为 OPEN；明细必须存在且属于本订单。
     * 数量 1—99 由 Bean Validation 保证；请求体中的 dishId 被忽略——本接口只改数量与备注，
     * 单价仍使用下单时快照，不允许借修改明细偷换价格；改价格属于修改菜谱，不属于本订单业务。
     */
    @Transactional
    public OrderResponse updateItem(Long orderId, Long itemId, OrderItemRequest request) {
        SalesOrder order = getOpenOrderOrThrow(orderId);
        SalesOrderItem item = getItemBelongingToOrder(orderId, itemId);
        item.setQuantity(request.quantity());
        item.setSubtotalAmount(calcSubtotal(item.getUnitPrice(), request.quantity()));
        item.setRemark(cleanRemark(request.remark()));
        salesOrderItemRepository.save(item);
        recalculateAmounts(order);
        return buildFullResponse(order);
    }

    /**
     * 删除订单明细。
     * 前置条件：订单必须存在且为 OPEN；明细必须存在且属于本订单。
     * 完成后重算金额并返回完整订单，方便前端直接刷新购物车和金额，无需再单独查询。
     */
    @Transactional
    public OrderResponse deleteItem(Long orderId, Long itemId) {
        SalesOrder order = getOpenOrderOrThrow(orderId);
        SalesOrderItem item = getItemBelongingToOrder(orderId, itemId);
        salesOrderItemRepository.delete(item);
        recalculateAmounts(order);
        return buildFullResponse(order);
    }

    /**
     * 模拟结账：把 OPEN 订单变为 PAID，并生成支付记录和收入账目。
     * 本方法在同一个事务中完成下面 10 步，任何一步失败（包括最后改餐桌状态）都会整体回滚，
     * 否则会出现“已收款但没有账目”或“订单已支付但餐桌仍占用”的脏状态：
     * 1. 加载订单并确认 OPEN（PAID/VOIDED 不能再次结账）；
     * 2. 加载明细并确认非空（空订单不允许结账）；
     * 3. 用明细小计重算原价，绝不使用前端提交的金额；
     * 4. 校验优惠：NONE 时优惠金额必须为 0；FULL_REDUCTION 时 0 ≤ 优惠 ≤ 原价；
     * 5. 计算应收 = 原价 - 优惠；
     * 6. 创建支付记录（支付方式、金额=应收、状态固定 SUCCESS、时间=现在）；
     * 7. 创建收入账目（类型 SALES_INCOME、营业日期=本机结账日期、金额=应收）；
     * 8. 更新订单为 PAID，实收=应收，记录结账时间；
     * 9. 餐桌恢复 IDLE；
     * 10. 返回包含明细、支付和账目的完整订单。
     * 防重复结账：二道防线——订单状态校验（第 1 步）+ 支付/账目存在性检查；
     * 数据库 order_id 唯一约束作为最后的兜底，即使并发穿透也不会落两条记录。
     */
    @Transactional
    public OrderResponse checkout(Long orderId, CheckoutRequest request) {
        SalesOrder order = salesOrderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("订单不存在：" + orderId));
        // 日结关账保护（文档 §4.4）：当天已经日结后不能再结账到该营业日，否则日结结果立刻失效。
        // 判断必须放在结账事务内做——前端隐藏按钮只是交互提示，不能替代业务保护；
        // 且结账生成的支付记录/收入账目 business_date=当天，若日结之后落单，日结的金额就对不上了。
        if (dailySettlementRepository.existsByBusinessDate(LocalDate.now())) {
            throw new IllegalArgumentException("今天已经日结，不能再结账");
        }
        if (order.getStatus() != OrderStatus.OPEN) {
            throw new IllegalArgumentException("订单 " + order.getOrderNo() + " 已" + statusText(order.getStatus()) + "，不能再次结账");
        }
        // 二道防线：即使状态被误改，已存在支付或账目也拒绝再次结账
        if (paymentRecordRepository.existsByOrderId(orderId) || accountEntryRepository.existsByOrderId(orderId)) {
            throw new IllegalArgumentException("订单 " + order.getOrderNo() + " 已有支付记录，不能重复结账");
        }

        List<SalesOrderItem> items = salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId);
        if (items.isEmpty()) {
            throw new IllegalArgumentException("订单没有菜品明细，不能结账");
        }

        // 原价以明细小计重算为准，订单上旧金额可能因历史异常而不准
        BigDecimal original = calculateOriginalAmount(items);
        // DTO 已限制最多两位小数；这里再统一为两位，保证首次响应和刷新后数据库值完全一致。
        BigDecimal discount = request.discountAmount().setScale(2, RoundingMode.UNNECESSARY);
        if (request.discountType() == DiscountType.NONE) {
            if (discount.compareTo(BigDecimal.ZERO) != 0) {
                throw new IllegalArgumentException("无优惠时优惠金额必须为 0");
            }
        } else if (discount.compareTo(original) > 0) {
            throw new IllegalArgumentException("优惠金额不能大于原价");
        }
        BigDecimal receivable = original.subtract(discount);

        LocalDateTime now = LocalDateTime.now();

        PaymentRecord payment = new PaymentRecord();
        payment.setOrderId(orderId);
        payment.setPaymentMethod(request.paymentMethod());
        payment.setPaymentAmount(receivable);
        payment.setPaymentStatus(PaymentStatus.SUCCESS);
        payment.setPaidAt(now);
        paymentRecordRepository.save(payment);

        AccountEntry entry = new AccountEntry();
        entry.setOrderId(orderId);
        entry.setBusinessDate(LocalDate.now());
        entry.setEntryType(AccountEntryType.SALES_INCOME);
        entry.setAmount(receivable);
        entry.setCreatedAt(now);
        accountEntryRepository.save(entry);

        order.setStatus(OrderStatus.PAID);
        order.setOriginalAmount(original);
        order.setDiscountAmount(discount);
        order.setReceivableAmount(receivable);
        order.setPaidAmount(receivable);
        order.setPaidAt(now);
        salesOrderRepository.save(order);

        DiningTable table = diningTableRepository.findById(order.getTableId())
                .orElseThrow(() -> new ResourceNotFoundException("订单关联的餐桌不存在：" + order.getTableId()));
        table.setStatus(TableStatus.IDLE);
        diningTableRepository.save(table);

        return toResponse(order, table, items, payment, entry);
    }

    /**
     * 作废误开的订单：OPEN → VOIDED，记录原因和时间，餐桌恢复 IDLE。
     * 规则（§4.7）：只允许作废 OPEN 订单；原因去首尾空格后非空且不超过 255 字符
     * （非空/长度由 Bean Validation 保证，这里做 trim 后落库）；
     * 已结账（PAID）订单不做退款，因此不能作废；作废是单向操作，不允许恢复。
     * 事务：订单状态与餐桌状态要么一起成功要么一起回滚。
     */
    @Transactional
    public OrderResponse voidOrder(Long orderId, VoidOrderRequest request) {
        SalesOrder order = salesOrderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("订单不存在：" + orderId));
        if (order.getStatus() != OrderStatus.OPEN) {
            throw new IllegalArgumentException("订单 " + order.getOrderNo() + " 已" + statusText(order.getStatus()) + "，不能作废");
        }

        LocalDateTime now = LocalDateTime.now();
        order.setStatus(OrderStatus.VOIDED);
        order.setVoidedAt(now);
        order.setVoidReason(request.reason().trim());
        salesOrderRepository.save(order);

        DiningTable table = diningTableRepository.findById(order.getTableId())
                .orElseThrow(() -> new ResourceNotFoundException("订单关联的餐桌不存在：" + order.getTableId()));
        table.setStatus(TableStatus.IDLE);
        diningTableRepository.save(table);

        return buildFullResponse(order);
    }

    /**
     * 查找必须处于 OPEN 状态的订单；订单不存在抛 404，非 OPEN 抛业务错误。
     * 已结账（PAID）或已作废（VOIDED）是终态，不允许任何明细变更——
     * 否则改完历史订单，支付记录和收入账目就会对不上。
     */
    private SalesOrder getOpenOrderOrThrow(Long orderId) {
        SalesOrder order = salesOrderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("订单不存在：" + orderId));
        if (order.getStatus() != OrderStatus.OPEN) {
            throw new IllegalArgumentException("订单 " + order.getOrderNo() + " 已" + statusText(order.getStatus()) + "，不能再修改");
        }
        return order;
    }

    /** 订单终态的中文描述，用于错误提示。 */
    private String statusText(OrderStatus status) {
        return switch (status) {
            case OPEN -> "开台";   // 理论上不会被调用，仅为 switch 全部覆盖
            case PAID -> "结账";
            case VOIDED -> "作废";
        };
    }

    /**
     * 查找属于指定订单的明细；明细不存在返回 404，不属于该订单抛业务错误。
     * 归属校验不能省：否则用订单 A 的接口就能操作订单 B 的明细，造成跨订单篡改。
     */
    private SalesOrderItem getItemBelongingToOrder(Long orderId, Long itemId) {
        SalesOrderItem item = salesOrderItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("订单明细不存在：" + itemId));
        if (!item.getOrderId().equals(orderId)) {
            throw new IllegalArgumentException("明细 " + itemId + " 不属于订单 " + orderId);
        }
        return item;
    }

    /**
     * 重新计算订单金额（新增/修改/删除明细后统一调用，三个入口共用同一逻辑）：
     * originalAmount = 所有明细小计之和；
     * discountAmount = OPEN 阶段固定 0（优惠只发生在结账环节，见第 9 节）；
     * receivableAmount = originalAmount - discountAmount；
     * paidAmount = 0.00（OPEN 订单尚未收款）。
     * 说明：不读取订单上旧金额做增量，而是用当前明细重算全量，避免遗漏导致脏数据的“累加漂移”。
     */
    private void recalculateAmounts(SalesOrder order) {
        List<SalesOrderItem> items = salesOrderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        BigDecimal original = calculateOriginalAmount(items);
        order.setOriginalAmount(original);
        order.setDiscountAmount(new BigDecimal("0.00"));
        order.setReceivableAmount(original);
        order.setPaidAmount(new BigDecimal("0.00"));
        salesOrderRepository.save(order);
    }

    /**
     * 计算订单原价 = 所有明细小计之和。
     * 明细操作重算与结账重算都调用它，保证同一订单前后金额口径一致。
     */
    private BigDecimal calculateOriginalAmount(List<SalesOrderItem> items) {
        return items.stream()
                .map(SalesOrderItem::getSubtotalAmount)
                .reduce(new BigDecimal("0.00"), BigDecimal::add);
    }

    /**
     * 计算明细小计 = 单价 × 数量。
     * 单价来自下单时的快照（两位小数），乘整数仍精确；再显式保留两位小数防止意外尾数。
     */
    private BigDecimal calcSubtotal(BigDecimal unitPrice, int quantity) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 清洗备注：去掉首尾空格；空白视为无备注存 null，避免"  "这类无意义备注。
     */
    private String cleanRemark(String remark) {
        if (remark == null) {
            return null;
        }
        String cleaned = remark.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * 按订单 ID 查询订单详情。
     * 订单不存在时返回 404；存在则组装完整结构（明细列表、支付、账目），
     * OPEN 订单的 payment/accountEntry 为 null，已结账订单会带上两段信息。
     */
    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id) {
        SalesOrder order = salesOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("订单不存在：" + id));
        return buildFullResponse(order);
    }

    /**
     * 按餐桌查询当前 OPEN 订单，用于前端刷新后恢复正在就餐桌台的订单。
     * 规则：餐桌不存在返回 404；餐桌没有未结账订单也返回 404，
     * 不返回伪造的“空订单”对象，避免前端误以为开了台。
     */
    @Transactional(readOnly = true)
    public OrderResponse getOpenOrderByTable(Long tableId) {
        DiningTable table = diningTableRepository.findById(tableId)
                .orElseThrow(() -> new ResourceNotFoundException("餐桌不存在：" + tableId));
        SalesOrder order = salesOrderRepository.findByTableIdAndStatus(tableId, OrderStatus.OPEN)
                .orElseThrow(() -> new ResourceNotFoundException("该餐桌当前没有未结账订单"));
        return buildFullResponse(order);
    }

    /**
     * 历史订单条件查询（第4天文档 §4.2）：
     * 1. 五个参数均可省略，省略即不按该条件过滤；
     * 2. 状态只允许 OPEN/PAID/VOIDED（Controller 层枚举转换失败自动返回 400）;
     * 3. 日期格式固定 yyyy-MM-dd，按订单 openedAt 的"自然日"筛选，开始与结束日期都包含当天；
     * 4. 开始日期晚于结束日期直接返回 400——参数传反会让任何日期范围都查不到数据，
     *    必须由后端主动拒绝而不是返回误导性的空列表；
     * 5. 结果按 openedAt 倒序（最新订单在前），不做分页（当前数据量小，合同明确不分页）。
     * 组装说明：项目数据量小，允许逐项组装 DTO——按 tableId 补桌号、按 orderId 补支付方式与状态，
     * 不去重写实体关联（文档 §6.2 明确允许，避免为省少量查询引入 JPA 关联嵌套导致序列化问题）。
     */
    @Transactional(readOnly = true)
    public List<OrderSummaryResponse> listOrders(String orderNo, OrderStatus status, Long tableId,
                                                 LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("开始日期不能晚于结束日期");
        }
        // 关键换算：结束日期用 plusDays(1) 求"次日 00:00"，形成 [开始日 00:00, 结束日次日 00:00) 半开区间。
        // 如果直接把结束日期当当天 00:00 比较，结束日当天中午之后结账的订单全部漏查（常见错误 §12）。
        LocalDateTime startAt = startDate == null ? null : startDate.atStartOfDay();
        LocalDateTime endBefore = endDate == null ? null : endDate.plusDays(1).atStartOfDay();
        return salesOrderRepository.search(orderNo, status, tableId, startAt, endBefore).stream()
                .map(this::toSummaryResponse)
                .toList();
    }

    /**
     * 组装历史订单列表项：从订单实体复制字段，再按需补查桌号和支付记录。
     * 说明：OPEN/VOIDED 订单没有支付记录，paymentMethod/paymentStatus 为 null；
     * 桌号补查失败按 null 处理而不是中断整组查询（脏数据防御，正常数据不会发生）。
     */
    private OrderSummaryResponse toSummaryResponse(SalesOrder order) {
        String tableNo = diningTableRepository.findById(order.getTableId())
                .map(DiningTable::getTableNo)
                .orElse(null);
        PaymentRecord payment = paymentRecordRepository.findByOrderId(order.getId()).orElse(null);
        return new OrderSummaryResponse(
                order.getId(),
                order.getOrderNo(),
                order.getTableId(),
                tableNo,
                order.getStatus(),
                order.getOriginalAmount(),
                order.getDiscountAmount(),
                order.getReceivableAmount(),
                order.getPaidAmount(),
                order.getOpenedAt(),
                order.getPaidAt(),
                order.getVoidedAt(),
                payment == null ? null : payment.getPaymentMethod(),
                payment == null ? null : payment.getPaymentStatus()
        );
    }

    /**
     * 组装订单详情：订单 + 明细列表 + 支付记录 + 收入账目，字段与 §4.2 合同一致。
     * 私有的统一入口，所有查询接口都用它，避免三个接口各自拼字段导致结构漂移。
     */
    private OrderResponse buildFullResponse(SalesOrder order) {
        DiningTable table = diningTableRepository.findById(order.getTableId())
                .orElseThrow(() -> new ResourceNotFoundException("订单关联的餐桌不存在：" + order.getTableId()));
        List<SalesOrderItem> items = salesOrderItemRepository.findByOrderIdOrderByIdAsc(order.getId());
        PaymentRecord payment = paymentRecordRepository.findByOrderId(order.getId()).orElse(null);
        AccountEntry entry = accountEntryRepository.findByOrderId(order.getId()).orElse(null);
        return toResponse(order, table, items, payment, entry);
    }

    /**
     * 生成唯一、可读的订单号：SO + 当天日期(YYYYMMDD) + 4 位序号。
     * 规则：查询当天已生成的最大订单号，序号 +1；当天第一单为 0001。
     * 并发说明：两个请求同时开台可能拿到相同序号，数据库 order_no 唯一约束会兜底
     * （全局异常处理器将其转为 409），不会落两条相同订单号。
     */
    private String generateOrderNo() {
        String prefix = ORDER_NO_PREFIX + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        int nextSeq = salesOrderRepository
                .findTopByOrderNoStartingWithOrderByOrderNoDesc(prefix)
                .map(last -> Integer.parseInt(last.getOrderNo().substring(prefix.length())))
                .orElse(0) + 1;
        return prefix + String.format("%04d", nextSeq);
    }

    /**
     * 把实体组装成 OrderResponse。
     * 说明：明细中的 dishName 取快照字段 dishNameSnapshot；
     * payment/entry 为 null 时原样返回 null（对应 OPEN 订单），不为空时转换成嵌套 DTO。
     */
    private OrderResponse toResponse(SalesOrder order,
                                     DiningTable table,
                                     List<SalesOrderItem> items,
                                     PaymentRecord payment,
                                     AccountEntry entry) {
        return new OrderResponse(
                order.getId(),
                order.getOrderNo(),
                order.getTableId(),
                table.getTableNo(),
                order.getStatus(),
                order.getOriginalAmount(),
                order.getDiscountAmount(),
                order.getReceivableAmount(),
                order.getPaidAmount(),
                order.getOpenedAt(),
                order.getPaidAt(),
                order.getVoidedAt(),
                order.getVoidReason(),
                items.stream().map(item -> new OrderResponse.OrderItemResponse(
                        item.getId(),
                        item.getDishId(),
                        item.getDishNameSnapshot(),
                        item.getUnitPrice(),
                        item.getQuantity(),
                        item.getSubtotalAmount(),
                        item.getRemark()
                )).toList(),
                payment == null ? null : new OrderResponse.PaymentResponse(
                        payment.getId(),
                        payment.getPaymentMethod(),
                        payment.getPaymentAmount(),
                        payment.getPaymentStatus(),
                        payment.getPaidAt()
                ),
                entry == null ? null : new OrderResponse.AccountEntryResponse(
                        entry.getId(),
                        entry.getBusinessDate(),
                        entry.getEntryType(),
                        entry.getAmount(),
                        entry.getCreatedAt()
                )
        );
    }
}
