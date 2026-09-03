package com.example.restaurant_backend;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.DailySettlement;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.PaymentRecord;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DailySettlementRepository;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.PaymentRecordRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第4天第二阶段：日结接口集成测试（文档 §7 与 §10 自动测试最低要求）。
 * 覆盖：正常日结金额/作废统计、空日期/未来日期/无订单日期/重复日结被拒、
 * 三方金额不一致回滚、已日结日期禁止继续结账、历史日结查询与区间/倒置校验。
 *
 * 关键测试技巧：
 * 1. 开发库可能已有历史订单/账目，日结测试不能依赖"某个真实日期没有数据"，
 *    因此测试订单结账后会把它在库里的 paidAt/支付时间/businessDate 改写到
 *    一个固定的、绝无历史数据的干净日期（2020-01-05），只在该日期做日结断言；
 * 2. 日结是财务结果，更新实体字段后在同一个 @Transactional 事务里由"自动 flush"
 *    生效（Hibernate 查询前会先提交内存中的变更），与真实结账链路一致。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class Day4SettlementTest {

    /** 项目数据全部是 2026 年的，这个日期绝对没有历史订单/账目，用作干净的日结日期。 */
    private static final LocalDate CLEAN_DATE = LocalDate.of(2020, 1, 5);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DishCategoryRepository dishCategoryRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private SalesOrderRepository salesOrderRepository;
    @Autowired
    private PaymentRecordRepository paymentRecordRepository;
    @Autowired
    private AccountEntryRepository accountEntryRepository;
    @Autowired
    private DailySettlementRepository dailySettlementRepository;

    // ---------- 用例 1：正常日结：金额正确、作废统计正确、可查询 ----------

    /**
     * 在干净日期放两单：一单结账 20.00、一单作废原价 5.00，
     * 日结后验证：paidOrderCount=1、voidedOrderCount=1、四类金额与作废金额正确；
     * 历史日结查询能按区间命中，日期倒置返回 400。
     */
    @Test
    void settleNormalDayCalculatesCorrectAmountsAndListable() throws Exception {
        Long paidOrderId = createPaidOrderOnCleanDate("D501", "日结金额菜", "10.00", 2, new BigDecimal("20.00"));
        Long voidedOrderId = createVoidedOrderOnCleanDate("D502", "日结作废菜", "5.00");

        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + CLEAN_DATE + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.businessDate").value(CLEAN_DATE.toString()))
                .andExpect(jsonPath("$.data.paidOrderCount").value(1))
                .andExpect(jsonPath("$.data.voidedOrderCount").value(1))
                .andExpect(jsonPath("$.data.originalAmount").value(20.0))
                .andExpect(jsonPath("$.data.discountAmount").value(0.0))
                .andExpect(jsonPath("$.data.receivableAmount").value(20.0))
                .andExpect(jsonPath("$.data.paidAmount").value(20.0))
                .andExpect(jsonPath("$.data.voidedAmount").value(5.0))
                .andExpect(jsonPath("$.data.confirmedAt").exists());

        // 历史日结查询：命中；区间包含该日时命中；区间不含时不命中；日期倒置 400
        JsonNode all = listData(get("/api/v1/settlements"));
        assertNotNull(findSettlement(all, CLEAN_DATE), "全部日结列表应包含刚生成的记录");

        JsonNode inRange = listData(get("/api/v1/settlements")
                .param("startDate", CLEAN_DATE.toString())
                .param("endDate", CLEAN_DATE.toString()));
        assertNotNull(findSettlement(inRange, CLEAN_DATE), "区间包含该营业日时应命中");

        JsonNode outOfRange = listData(get("/api/v1/settlements")
                .param("startDate", CLEAN_DATE.plusDays(1).toString())
                .param("endDate", CLEAN_DATE.plusDays(2).toString()));
        assertNull(findSettlement(outOfRange, CLEAN_DATE), "区间不包含该营业日时不应命中");

        mockMvc.perform(get("/api/v1/settlements")
                        .param("startDate", CLEAN_DATE.plusDays(1).toString())
                        .param("endDate", CLEAN_DATE.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("开始日期不能晚于结束日期"));
    }

    // ---------- 用例 2：空日期被拒 ----------

    /** 请求体不传 businessDate（或传 null）返回 400，且不写任何日结记录。 */
    @Test
    void settleEmptyDateRejected() throws Exception {
        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("营业日期不能为空"));
    }

    // ---------- 用例 3：未来日期被拒 ----------

    /** 明天的营业日期不允许日结（当天还在营业中，收入未结束）。 */
    @Test
    void settleFutureDateRejected() throws Exception {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + tomorrow + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("营业日期不能是未来日期：" + tomorrow));
    }

    // ---------- 用例 4：无已支付订单的日期被拒 ----------

    /** 没有任何 PAID 订单的营业日期不允许日结（没有真实收入，日结无意义）。 */
    @Test
    void settleDateWithoutPaidOrdersRejected() throws Exception {
        LocalDate emptyDate = LocalDate.of(2000, 1, 1);
        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + emptyDate + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("营业日期 " + emptyDate + " 没有已支付订单，不能日结"));
    }

    // ---------- 用例 5：同一营业日只能日结一次 ----------

    /**
     * 第一次日结成功；第二次返回 400；数据库仍只有一条记录
     * （业务校验拦截 + business_date 唯一约束兜底）。
     */
    @Test
    void duplicateSettlementRejectedAndOnlyOneRow() throws Exception {
        createPaidOrderOnCleanDate("D503", "重复日结菜", "10.00", 1, new BigDecimal("10.00"));

        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + CLEAN_DATE + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + CLEAN_DATE + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("营业日期 " + CLEAN_DATE + " 已经日结，不能重复生成"));

        long count = dailySettlementRepository.findAll().stream()
                .filter(s -> s.getBusinessDate().equals(CLEAN_DATE))
                .count();
        assertEquals(1, count, "重复日结后数据库仍只能有一条记录");
    }

    // ---------- 用例 6：订单/支付/账目金额不一致时日结失败并回滚 ----------

    /**
     * 人为把支付记录金额改成 99.00（订单实收是 20.00），日结必须拒绝并给出清楚错误，
     * 且不能落下任何日结记录（事务回滚）。
     */
    @Test
    void amountInconsistencyRejectedAndRollsBack() throws Exception {
        Long orderId = createPaidOrderOnCleanDate("D504", "对账不一致菜", "10.00", 2, new BigDecimal("20.00"));

        // 制造"订单实收 20.00 ≠ 支付记录 99.00"的不一致
        PaymentRecord payment = paymentRecordRepository.findByOrderId(orderId).orElseThrow();
        payment.setPaymentAmount(new BigDecimal("99.00"));
        paymentRecordRepository.save(payment);

        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + CLEAN_DATE + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "日结失败：订单实收合计 20.00 与支付记录合计 99.00 不一致，请核实后再日结"));

        assertTrue(dailySettlementRepository.findByBusinessDate(CLEAN_DATE).isEmpty(),
                "金额不一致时日结必须整体回滚，不留下任何日结记录");
    }

    // ---------- 用例 7：已日结日期不能再结账 ----------

    /**
     * 今天结账一单 → 日结今天成功 → 再开台点菜后结账必须被后端拒绝（400）；
     * 日结保护在后端事务内，前端隐藏按钮不能替代。
     */
    @Test
    void checkoutBlockedAfterSettlement() throws Exception {
        DiningTable tableA = createTable("D505A");
        Dish dish = createDish("关账前结账单", "10.00", DishStatus.ON_SALE);
        Long firstOrderId = openOrder(tableA.getId());
        postItem(firstOrderId, dish.getId(), 1, null);
        checkout(firstOrderId);

        LocalDate today = LocalDate.now();
        mockMvc.perform(post("/api/v1/settlements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"" + today + "\"}"))
                .andExpect(status().isOk());

        // 日结后：新开的订单不能再结账（开台与点菜本身仍允许）
        DiningTable tableB = createTable("D505B");
        Long secondOrderId = openOrder(tableB.getId());
        postItem(secondOrderId, dish.getId(), 1, null);
        mockMvc.perform(post("/api/v1/orders/" + secondOrderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("今天已经日结，不能再结账"));
    }

    // ---------- 公共辅助方法 ----------

    /** 开台→点菜→结账，然后把支付时间/账目营业日期改到干净日期，返回订单 ID。 */
    private Long createPaidOrderOnCleanDate(String tableNo, String dishName, String price,
                                            int quantity, BigDecimal expectedPaid) throws Exception {
        DiningTable table = createTable(tableNo);
        Dish dish = createDish(dishName, price, DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), quantity, null);
        checkout(orderId);
        // 改写时间到干净日期：订单 paidAt 与支付记录 paidAt 设为当天 15:00，账目营业日期同一天
        moveOrderToDate(orderId, CLEAN_DATE, 15, 0);
        assertEquals(0, expectedPaid.compareTo(salesOrderRepository.findById(orderId).orElseThrow().getPaidAmount()));
        return orderId;
    }

    /** 开台→点菜→作废，把作废时间改到干净日期，返回订单 ID。 */
    private Long createVoidedOrderOnCleanDate(String tableNo, String dishName, String price) throws Exception {
        DiningTable table = createTable(tableNo);
        Dish dish = createDish(dishName, price, DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 1, null);
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"日结测试作废\"}"))
                .andExpect(status().isOk());
        SalesOrder order = salesOrderRepository.findById(orderId).orElseThrow();
        order.setVoidedAt(CLEAN_DATE.atTime(16, 0));
        salesOrderRepository.save(order);
        return orderId;
    }

    /** 把已支付订单的 paidAt、支付记录 paidAt、账目 businessDate 改写到指定日期（模拟历史营业日）。 */
    private void moveOrderToDate(Long orderId, LocalDate date, int hour, int minute) {
        SalesOrder order = salesOrderRepository.findById(orderId).orElseThrow();
        order.setPaidAt(date.atTime(hour, minute));
        salesOrderRepository.save(order);
        PaymentRecord payment = paymentRecordRepository.findByOrderId(orderId).orElseThrow();
        payment.setPaidAt(date.atTime(hour, minute));
        paymentRecordRepository.save(payment);
        AccountEntry entry = accountEntryRepository.findByOrderId(orderId).orElseThrow();
        entry.setBusinessDate(date);
        accountEntryRepository.save(entry);
    }

    /** 发送 GET 请求并返回响应中的 data 数组。 */
    private JsonNode listData(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data");
    }

    /** 在日结列表中按营业日期查找；找不到返回 null。 */
    private JsonNode findSettlement(JsonNode data, LocalDate businessDate) {
        if (!data.isArray()) {
            return null;
        }
        for (JsonNode node : data) {
            if (node.path("businessDate").asText().equals(businessDate.toString())) {
                return node;
            }
        }
        return null;
    }

    /** 创建一张 IDLE 餐桌。 */
    private DiningTable createTable(String tableNo) {
        DiningTable table = new DiningTable();
        table.setTableNo(tableNo);
        table.setCapacity(4);
        table.setStatus(TableStatus.IDLE);
        return diningTableRepository.save(table);
    }

    /** 创建一道在售菜品（挂靠独立分类）。 */
    private Dish createDish(String name, String price, DishStatus status) {
        DishCategory category = new DishCategory();
        category.setName("日结测试分类-" + name);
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

    /** 添加明细。 */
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
