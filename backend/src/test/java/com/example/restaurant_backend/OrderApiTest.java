package com.example.restaurant_backend;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.example.restaurant_backend.dto.CheckoutRequest;
import com.example.restaurant_backend.dto.OpenOrderRequest;
import com.example.restaurant_backend.dto.OrderItemRequest;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.DiscountType;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.PaymentMethod;
import com.example.restaurant_backend.entity.PaymentRecord;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.SalesOrderItem;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.PaymentRecordRepository;
import com.example.restaurant_backend.repository.SalesOrderItemRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import com.example.restaurant_backend.service.OrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 订单全流程接口集成测试（第3天文档 §11 自动测试最低要求）。
 * 测试方式：@SpringBootTest + MockMvc 走真实 Controller → Service → Repository → MySQL 链路，
 * 保证业务规则（开台、金额重算、停售、重复结账、作废）与真实环境一致；
 * 类上 @Transactional 让每个测试方法结束时自动回滚，不向开发库残留测试数据。
 * 测试数据全部自建（分类/菜品/餐桌），不依赖演示数据是否存在，保证可重复运行。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class OrderApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private DishCategoryRepository dishCategoryRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private SalesOrderRepository salesOrderRepository;
    @Autowired
    private SalesOrderItemRepository salesOrderItemRepository;
    @Autowired
    private PaymentRecordRepository paymentRecordRepository;
    @Autowired
    private AccountEntryRepository accountEntryRepository;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrderService orderService;

    // ---------- 用例 1：正常开台，餐桌从 IDLE 变为 DINING ----------

    /**
     * 开台成功：返回 OPEN 订单（金额全 0、无明细），餐桌变为 DINING。
     */
    @Test
    void openOrderCreatesOpenOrderAndTableDining() throws Exception {
        DiningTable table = createTable("T001");

        mockMvc.perform(post("/api/v1/orders/open")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.tableId").value(table.getId().intValue()))
                .andExpect(jsonPath("$.data.originalAmount").value(0.0))
                .andExpect(jsonPath("$.data.items").isEmpty());

        assertEquals(TableStatus.DINING, diningTableRepository.findById(table.getId()).orElseThrow().getStatus(),
                "开台后餐桌必须是 DINING");
    }

    // ---------- 用例 2：同桌重复开台被拒绝 ----------

    /**
     * 同一张餐桌第二次开台返回 400，且不会生成第二张订单。
     */
    @Test
    void openOrderSameTableTwiceRejected() throws Exception {
        DiningTable table = createTable("T002");
        String body = "{\"tableId\":" + table.getId() + "}";

        mockMvc.perform(post("/api/v1/orders/open").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/open").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该餐桌已有未结账订单，请先结账或作废"));

        long orderCount = salesOrderRepository.findAll().stream()
                .filter(o -> o.getTableId().equals(table.getId()))
                .count();
        assertEquals(1, orderCount, "同一餐桌只允许一张订单");
    }

    // ---------- 用例 3：添加在售菜品后金额正确（快照+小计+总价） ----------

    /**
     * 添加在售菜品后：明细保存菜名/单价快照，小计与订单原价由后端按 10.00×2=20.00 计算。
     */
    @Test
    void addItemCalculatesAmountsFromServerSidePrice() throws Exception {
        DiningTable table = createTable("T003");
        Dish dish = createDish("测试热菜A", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + dish.getId() + ",\"quantity\":2,\"remark\":\"不要辣\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalAmount").value(20.0))
                .andExpect(jsonPath("$.data.items[0].dishName").value("测试热菜A"))
                .andExpect(jsonPath("$.data.items[0].unitPrice").value(10.0))
                .andExpect(jsonPath("$.data.items[0].quantity").value(2))
                .andExpect(jsonPath("$.data.items[0].subtotalAmount").value(20.0));

        SalesOrder order = salesOrderRepository.findById(orderId).orElseThrow();
        assertEquals(0, order.getOriginalAmount().compareTo(new BigDecimal("20.00")), "订单原价必须是 20.00");
        SalesOrderItem item = salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId).get(0);
        assertEquals("测试热菜A", item.getDishNameSnapshot(), "明细必须保存菜名快照");
        assertEquals(0, item.getUnitPrice().compareTo(new BigDecimal("10.00")), "明细必须保存单价快照");
    }

    // ---------- 用例 4（增强）：同菜重复下单合并数量 ----------

    /**
     * 同一道菜再次下单时合并到同一行明细，数量累加且不超过 99。
     */
    @Test
    void addSameDishMergesQuantity() throws Exception {
        DiningTable table = createTable("T004");
        Dish dish = createDish("测试热菜B", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());

        postItem(orderId, dish.getId(), 2, null);
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + dish.getId() + ",\"quantity\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].quantity").value(5))
                .andExpect(jsonPath("$.data.originalAmount").value(50.0));
    }

    // ---------- 用例 5（增强）：修改/删除明细后金额重算 ----------

    /**
     * 修改数量后小计重算；删除明细后总价同步减少，全部由后端计算。
     */
    @Test
    void updateAndDeleteItemRecalculateAmounts() throws Exception {
        DiningTable table = createTable("T005");
        Dish dish = createDish("测试热菜C", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, null);
        Long itemId = salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId).get(0).getId();

        mockMvc.perform(put("/api/v1/orders/" + orderId + "/items/" + itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalAmount").value(40.0));

        mockMvc.perform(delete("/api/v1/orders/" + orderId + "/items/" + itemId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalAmount").value(0.0))
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    // ---------- 用例 6：停售菜品、非法数量被拒绝 ----------

    /**
     * 停售菜品不能加入新订单；数量 0 或 100 被 Bean Validation 拒绝。
     */
    @Test
    void offSaleDishAndInvalidQuantityRejected() throws Exception {
        DiningTable table = createTable("T006");
        Dish offSaleDish = createDish("测试停售菜", "10.00", DishStatus.OFF_SALE);
        Dish onSaleDish = createDish("测试在售菜D", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + offSaleDish.getId() + ",\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("菜品「测试停售菜」已停售，不能加入新订单"));

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + onSaleDish.getId() + ",\"quantity\":0}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + onSaleDish.getId() + ",\"quantity\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("数量最多为 99"));

        assertTrue(salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId).isEmpty(), "非法请求不能留下明细");
    }

    // ---------- 用例 7（增强）：明细必须属于地址中的订单 ----------

    /**
     * 用订单 A 的接口修改订单 B 的明细必须被拒绝（防止跨订单篡改）。
     */
    @Test
    void itemBelongsToOrderEnforced() throws Exception {
        DiningTable tableA = createTable("T007A");
        DiningTable tableB = createTable("T007B");
        Dish dish = createDish("测试热菜E", "10.00", DishStatus.ON_SALE);
        Long orderA = openOrder(tableA.getId());
        Long orderB = openOrder(tableB.getId());
        postItem(orderA, dish.getId(), 1, null);
        Long itemId = salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderA).get(0).getId();

        mockMvc.perform(put("/api/v1/orders/" + orderB + "/items/" + itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("明细 " + itemId + " 不属于订单 " + orderB));
    }

    // ---------- 用例 8：正常结账同时生成一条支付记录和一条收入账目 ----------

    /**
     * 结账（无优惠）后：订单 PAID、实收=应收；支付记录与收入账目各一条且金额一致；
     * 餐桌恢复 IDLE；营业日期为今天。
     */
    @Test
    void checkoutCreatesPaymentAndAccountEntry() throws Exception {
        DiningTable table = createTable("T008");
        Dish dish = createDish("测试热菜F", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, null);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.paidAmount").value(20.0))
                .andExpect(jsonPath("$.data.payment.paymentMethod").value("CASH"))
                .andExpect(jsonPath("$.data.payment.paymentStatus").value("SUCCESS"))
                .andExpect(jsonPath("$.data.payment.paymentAmount").value(20.0))
                .andExpect(jsonPath("$.data.accountEntry.entryType").value("SALES_INCOME"))
                .andExpect(jsonPath("$.data.accountEntry.amount").value(20.0));

        Optional<PaymentRecord> payment = paymentRecordRepository.findByOrderId(orderId);
        Optional<AccountEntry> entry = accountEntryRepository.findByOrderId(orderId);
        assertTrue(payment.isPresent(), "必须生成一条支付记录");
        assertTrue(entry.isPresent(), "必须生成一条收入账目");
        assertEquals(0, payment.get().getPaymentAmount().compareTo(new BigDecimal("20.00")));
        assertEquals(0, entry.get().getAmount().compareTo(new BigDecimal("20.00")));
        assertEquals(java.time.LocalDate.now(), entry.get().getBusinessDate(), "营业日期取本机结账日期");
        assertEquals(TableStatus.IDLE, diningTableRepository.findById(table.getId()).orElseThrow().getStatus(),
                "结账后餐桌必须恢复 IDLE");
    }

    // ---------- 用例 9：空订单不能结账 ----------

    /**
     * 没有任何明细的订单结账返回 400，且不写支付记录和账目。
     */
    @Test
    void emptyOrderCheckoutRejected() throws Exception {
        DiningTable table = createTable("T009");
        Long orderId = openOrder(table.getId());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("订单没有菜品明细，不能结账"));

        assertTrue(paymentRecordRepository.findByOrderId(orderId).isEmpty());
        assertTrue(accountEntryRepository.findByOrderId(orderId).isEmpty());
    }

    // ---------- 用例 10：优惠大于原价被拒绝 ----------

    /**
     * 固定金额优惠超过原价（100.00 > 20.00）返回 400；无优惠却带优惠金额同样被拒。
     */
    @Test
    void discountGreaterThanOriginalRejected() throws Exception {
        DiningTable table = createTable("T010");
        Dish dish = createDish("测试热菜G", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, null);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"FULL_REDUCTION\",\"discountAmount\":\"100.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("优惠金额不能大于原价"));

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"5.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("无优惠时优惠金额必须为 0"));
    }

    // ---------- 用例 11：重复结账不会生成重复记录 ----------

    /**
     * 结账成功后再次结账返回 400；支付记录和收入账目仍各只有一条。
     */
    @Test
    void repeatCheckoutDoesNotCreateDuplicates() throws Exception {
        DiningTable table = createTable("T011");
        Dish dish = createDish("测试热菜H", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, null);
        String checkoutBody = "{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}";

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("订单 " + salesOrderRepository.findById(orderId).orElseThrow().getOrderNo() + " 已结账，不能再次结账"));

        assertEquals(1, paymentRecordRepository.findAll().stream()
                        .filter(p -> p.getOrderId().equals(orderId)).count(),
                "重复结账后支付记录必须仍只有一条");
        assertEquals(1, accountEntryRepository.findAll().stream()
                        .filter(e -> e.getOrderId().equals(orderId)).count(),
                "重复结账后收入账目必须仍只有一条");
    }

    // ---------- 用例 12：已支付订单不能修改 ----------

    /**
     * 已支付订单不能添加、修改、删除明细，也不能再次结账。
     */
    @Test
    void paidOrderCannotBeModified() throws Exception {
        DiningTable table = createTable("T012");
        Dish dish = createDish("测试热菜I", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 1, null);
        Long itemId = salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId).get(0).getId();
        checkout(orderId);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + dish.getId() + ",\"quantity\":1}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/orders/" + orderId + "/items/" + itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/v1/orders/" + orderId + "/items/" + itemId))
                .andExpect(status().isBadRequest());

        assertEquals(1, salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId).size(),
                "已支付订单明细必须原样保留");
    }

    // ---------- 用例 13：作废 OPEN 订单后餐桌恢复空闲 ----------

    /**
     * 作废 OPEN 订单：订单变为 VOIDED（记录原因与时间），餐桌恢复 IDLE。
     */
    @Test
    void voidOpenOrderReleasesTable() throws Exception {
        DiningTable table = createTable("T013");
        Long orderId = openOrder(table.getId());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"顾客临时离店\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VOIDED"))
                .andExpect(jsonPath("$.data.voidReason").value("顾客临时离店"));

        SalesOrder order = salesOrderRepository.findById(orderId).orElseThrow();
        assertEquals(OrderStatus.VOIDED, order.getStatus());
        assertNotNull(order.getVoidedAt(), "作废时间必须落库");
        assertEquals("顾客临时离店", order.getVoidReason());
        assertEquals(TableStatus.IDLE, diningTableRepository.findById(table.getId()).orElseThrow().getStatus(),
                "作废后餐桌必须恢复 IDLE");
    }

    // ---------- 用例 14（增强）：已作废订单不可再修改/再作废 ----------

    /**
     * 已作废订单：不能再修改明细，也不能重复作废。
     */
    @Test
    void voidedOrderCannotBeModifiedOrVoidedAgain() throws Exception {
        DiningTable table = createTable("T014");
        Long orderId = openOrder(table.getId());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"误开\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":1,\"quantity\":1}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"again\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- 用例 15：两个查询接口可以恢复真实订单 ----------

    /**
     * 按订单 ID 和按餐桌查询 OPEN 订单都应返回同一条持久化数据，
     * 这是前端刷新页面后恢复餐桌、订单号和购物车的基础。
     */
    @Test
    void queryOrderByIdAndTableRestoresPersistedOrder() throws Exception {
        DiningTable table = createTable("T015");
        Dish dish = createDish("恢复查询测试菜", "12.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, "少盐");

        mockMvc.perform(get("/api/v1/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(orderId.intValue()))
                .andExpect(jsonPath("$.data.tableId").value(table.getId().intValue()))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.items[0].dishName").value("恢复查询测试菜"))
                .andExpect(jsonPath("$.data.items[0].quantity").value(2));

        mockMvc.perform(get("/api/v1/orders/open")
                        .param("tableId", table.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(orderId.intValue()))
                .andExpect(jsonPath("$.data.originalAmount").value(24.0));
    }

    // ---------- 用例 16：两种扫码方式都能完成固定金额优惠结账 ----------

    /**
     * 模拟微信和模拟支付宝分别执行一次真实结账，验证合法 FULL_REDUCTION、实收金额、
     * 支付方式和刷新后的订单详情都能从数据库正确恢复。
     */
    @ParameterizedTest
    @ValueSource(strings = {"WECHAT_SIMULATED", "ALIPAY_SIMULATED"})
    void fullReductionWorksWithBothSimulatedPaymentMethods(String paymentMethod) throws Exception {
        DiningTable table = createTable("T016-" + paymentMethod.charAt(0));
        Dish dish = createDish("模拟支付测试菜-" + paymentMethod, "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, null);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"FULL_REDUCTION\",\"discountAmount\":\"5.50\",\"paymentMethod\":\""
                                + paymentMethod + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalAmount").value(20.0))
                .andExpect(jsonPath("$.data.discountAmount").value(5.5))
                .andExpect(jsonPath("$.data.receivableAmount").value(14.5))
                .andExpect(jsonPath("$.data.paidAmount").value(14.5))
                .andExpect(jsonPath("$.data.payment.paymentMethod").value(paymentMethod))
                .andExpect(jsonPath("$.data.accountEntry.amount").value(14.5));

        mockMvc.perform(get("/api/v1/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.payment.paymentMethod").value(paymentMethod))
                .andExpect(jsonPath("$.data.discountAmount").value(5.5));
    }

    // ---------- 用例 17：优惠金额最多保留两位小数 ----------

    /** 三位小数会导致首次响应与 DECIMAL(10,2) 落库值不一致，因此必须在 DTO 层拒绝。 */
    @Test
    void discountWithMoreThanTwoDecimalPlacesRejected() throws Exception {
        DiningTable table = createTable("T017");
        Dish dish = createDish("金额精度测试菜", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 1, null);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"FULL_REDUCTION\",\"discountAmount\":\"1.001\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("优惠金额最多保留两位小数"));

        assertEquals(OrderStatus.OPEN, salesOrderRepository.findById(orderId).orElseThrow().getStatus());
        assertTrue(paymentRecordRepository.findByOrderId(orderId).isEmpty());
    }

    // ---------- 用例 18：并发开台仍只能成功一次 ----------

    /**
     * 两个线程同时为同一餐桌开台。餐桌悲观锁应使请求排队，最终只有一个成功、
     * 数据库也只有一张 OPEN 订单。该测试不使用测试外层事务，以便两个线程看到真实提交结果。
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentOpenSameTableCreatesOnlyOneOpenOrder() throws Exception {
        DiningTable table = createTable("T018-" + System.nanoTime());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Boolean> task = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                orderService.openOrder(new OpenOrderRequest(table.getId()));
                return true;
            } catch (IllegalArgumentException expectedConflict) {
                return false;
            }
        };

        try {
            Future<Boolean> first = executor.submit(task);
            Future<Boolean> second = executor.submit(task);
            assertTrue(ready.await(5, TimeUnit.SECONDS), "两个并发任务应及时准备完成");
            start.countDown();

            int successCount = (first.get(10, TimeUnit.SECONDS) ? 1 : 0)
                    + (second.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, successCount, "同一餐桌并发开台只能有一个请求成功");

            long openOrderCount = salesOrderRepository.findAll().stream()
                    .filter(order -> order.getTableId().equals(table.getId()))
                    .filter(order -> order.getStatus() == OrderStatus.OPEN)
                    .count();
            assertEquals(1, openOrderCount, "数据库中同一餐桌只能存在一张 OPEN 订单");
        } finally {
            executor.shutdownNow();
            salesOrderRepository.findAll().stream()
                    .filter(order -> order.getTableId().equals(table.getId()))
                    .forEach(salesOrderRepository::delete);
            diningTableRepository.findById(table.getId()).ifPresent(diningTableRepository::delete);
        }
    }

    // ---------- 用例 19：结账后半段失败必须整体回滚 ----------

    /**
     * 人为删除订单关联餐桌，让结账在创建支付和账目之后失败；事务必须回滚前面所有写入，
     * 订单仍为 OPEN，且不存在支付记录和收入账目。
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void checkoutFailureRollsBackPaymentAccountAndOrder() {
        DiningTable table = createTable("T019-" + System.nanoTime());
        Dish dish = createDish("事务回滚测试菜-" + System.nanoTime(), "10.00", DishStatus.ON_SALE);
        Long orderId = orderService.openOrder(new OpenOrderRequest(table.getId())).id();
        orderService.addItem(orderId, new OrderItemRequest(dish.getId(), 1, null));

        // 故意制造结账后半段异常：支付和账目写入后，系统找不到应释放的餐桌。
        diningTableRepository.deleteById(table.getId());

        try {
            assertThrows(ResourceNotFoundException.class, () -> orderService.checkout(
                    orderId,
                    new CheckoutRequest(DiscountType.NONE, new BigDecimal("0.00"), PaymentMethod.CASH)
            ));

            assertEquals(OrderStatus.OPEN, salesOrderRepository.findById(orderId).orElseThrow().getStatus(),
                    "结账失败后订单状态必须回滚为 OPEN");
            assertTrue(paymentRecordRepository.findByOrderId(orderId).isEmpty(),
                    "结账失败不能留下支付记录");
            assertTrue(accountEntryRepository.findByOrderId(orderId).isEmpty(),
                    "结账失败不能留下收入账目");
        } finally {
            salesOrderItemRepository.deleteAll(salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId));
            salesOrderRepository.findById(orderId).ifPresent(salesOrderRepository::delete);
            dishRepository.findById(dish.getId()).ifPresent(dishRepository::delete);
            dishCategoryRepository.findById(dish.getCategory().getId()).ifPresent(dishCategoryRepository::delete);
        }
    }

    // ---------- 公共辅助方法 ----------

    /** 创建一张 IDLE 餐桌并返回，桌号用前缀 T0 + 随机串避免同一事务内重复。 */
    private DiningTable createTable(String tableNo) {
        DiningTable table = new DiningTable();
        table.setTableNo(tableNo);
        table.setCapacity(4);
        table.setStatus(TableStatus.IDLE);
        return diningTableRepository.save(table);
    }

    /** 创建一道指定状态、指定价格的菜品（挂靠新建分类，独立于演示数据）。 */
    private Dish createDish(String name, String price, DishStatus status) {
        DishCategory category = new DishCategory();
        category.setName("测试分类-" + name);
        category.setSortNo(99);
        category.setEnabled(true);
        DishCategory savedCategory = dishCategoryRepository.save(category);

        Dish dish = new Dish();
        dish.setCategory(savedCategory);
        dish.setName(name);
        dish.setSalePrice(new BigDecimal(price));
        dish.setStatus(status);
        dish.setDescription(null);
        return dishRepository.save(dish);
    }

    /** 开台并返回订单 ID。 */
    private Long openOrder(Long tableId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/orders/open")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + tableId + "}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data").path("id").asLong();
    }

    /** 添加明细并断言成功。remark 为 null 时不传该字段。 */
    private void postItem(Long orderId, Long dishId, int quantity, String remark) throws Exception {
        String body = remark == null
                ? "{\"dishId\":" + dishId + ",\"quantity\":" + quantity + "}"
                : "{\"dishId\":" + dishId + ",\"quantity\":" + quantity + ",\"remark\":\"" + remark + "\"}";
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    /** 无优惠现金结账。 */
    private void checkout(Long orderId) throws Exception {
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isOk());
    }
}
