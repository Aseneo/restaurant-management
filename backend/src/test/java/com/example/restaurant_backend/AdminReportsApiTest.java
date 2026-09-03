package com.example.restaurant_backend;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.example.restaurant_backend.entity.AccountEntry;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.PaymentRecord;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.PaymentRecordRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 追加开发第四优先级：管理员经营统计接口集成测试（文档 §8 与 §11）。
 * 覆盖：月度汇总（口径/营业日/支付构成/未来月份与格式校验）、
 * 品类销售（数量金额占比）、全量菜品（零销量在场、停售标记、已删除快照保留、keyword/categoryId 筛选）、
 * 支付方式构成（三种方式都在场、缺失补 0、占比）、CASHIER 访问报表 403。
 * 所有统计测试用 2020-01 旧日期构造数据（该区间绝无开发库真实订单），并按 ID 查找断言，数据无关。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class AdminReportsApiTest {

    private static final LocalDate D1 = LocalDate.of(2020, 1, 5);
    private static final LocalDate D2 = LocalDate.of(2020, 1, 6);
    private static final LocalDate D3 = LocalDate.of(2020, 1, 10);
    private static final LocalDate D4 = LocalDate.of(2020, 1, 15);
    private static final LocalDate D5 = LocalDate.of(2020, 1, 20);
    private static final LocalDate D6 = LocalDate.of(2020, 1, 18);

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

    // ---------- 用例 1：月度汇总：口径、营业日、支付构成与校验 ----------

    /**
     * 2020-01 放三单（CASH 20.00/05 日、微信 30.00/05 日、支付宝 40.00/06 日）：
     * paidOrderCount=3、金额合计 90.00、客单价 30.00、营业日 2 天、日结 0 天（该月无日结记录）；
     * 三种支付方式各一条；未来月份/非法格式/空月份均 400。
     */
    @Test
    void monthlySummaryCalculatesMetricsAndPaymentBreakdown() throws Exception {
        createPaidOrderOn(D1, "月度现金菜", "10.00", 2, "CASH");    // 20.00
        createPaidOrderOn(D1, "月度微信菜", "10.00", 3, "WECHAT_SIMULATED"); // 30.00
        createPaidOrderOn(D2, "月度支付宝菜", "10.00", 4, "ALIPAY_SIMULATED"); // 40.00

        mockMvc.perform(get("/api/v1/reports/monthly-summary").param("month", "2020-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.month").value("2020-01"))
                .andExpect(jsonPath("$.data.operatingDayCount").value(2))
                .andExpect(jsonPath("$.data.settledDayCount").value(0))
                .andExpect(jsonPath("$.data.paidOrderCount").value(3))
                .andExpect(jsonPath("$.data.originalAmount").value(90.0))
                .andExpect(jsonPath("$.data.discountAmount").value(0.0))
                .andExpect(jsonPath("$.data.paidAmount").value(90.0))
                .andExpect(jsonPath("$.data.averageOrderAmount").value(30.0));

        // 支付构成：三种都返回，金额/笔数正确
        JsonNode summary = listData(get("/api/v1/reports/monthly-summary").param("month", "2020-01"));
        JsonNode breakdown = summary.path("paymentBreakdown");
        JsonNode cash = findByField(breakdown, "paymentMethod", "CASH");
        JsonNode wechat = findByField(breakdown, "paymentMethod", "WECHAT_SIMULATED");
        JsonNode alipay = findByField(breakdown, "paymentMethod", "ALIPAY_SIMULATED");
        assertEquals(1, cash.path("orderCount").asInt());
        assertEquals(20.0, cash.path("amount").asDouble(), 0.001);
        assertEquals(30.0, wechat.path("amount").asDouble(), 0.001);
        assertEquals(40.0, alipay.path("amount").asDouble(), 0.001);

        // 未来月份 / 非法格式 / 空月份
        String nextMonth = java.time.YearMonth.now().plusMonths(1).toString();
        mockMvc.perform(get("/api/v1/reports/monthly-summary").param("month", nextMonth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(java.lang.String.format("不能查询未来月份的报表：%s-%02d",
                        java.time.YearMonth.now().plusMonths(1).getYear(),
                        java.time.YearMonth.now().plusMonths(1).getMonthValue())));
        mockMvc.perform(get("/api/v1/reports/monthly-summary").param("month", "2026/09"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("月份格式必须为 yyyy-MM（例如 2026-09）：2026/09"));
        mockMvc.perform(get("/api/v1/reports/monthly-summary"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("月份不能为空"));
    }

    // ---------- 用例 2：品类销售：数量/金额占比正确 ----------

    /**
     * 2020-01-10：品类A 卖 3 份（30.00）、品类B 卖 1 份（10.00）：
     * A 的 quantityShare/amountShare 都是 75.00，B 都是 25.00；金额为原价销售额。
     */
    @Test
    void categorySalesCalculatesShares() throws Exception {
        Dish dishA = createDishInNewCategory("品类A菜", "10.00", DishStatus.ON_SALE);
        Dish dishB = createDishInNewCategory("品类B菜", "10.00", DishStatus.ON_SALE);
        createPaidOrderWith(D3, dishA.getId(), 3, "CASH");
        createPaidOrderWith(D3, dishB.getId(), 1, "CASH");

        JsonNode data = listData(get("/api/v1/reports/category-sales")
                .param("startDate", D3.toString()).param("endDate", D3.toString()));
        JsonNode rowA = findByField(data, "categoryId", dishA.getCategory().getId().intValue());
        JsonNode rowB = findByField(data, "categoryId", dishB.getCategory().getId().intValue());
        assertTrue(rowA != null && rowB != null, "两个品类都必须返回");
        assertEquals(3, rowA.path("quantity").asInt());
        assertEquals(30.0, rowA.path("originalSalesAmount").asDouble(), 0.001);
        assertEquals(75.0, rowA.path("quantityShare").asDouble(), 0.001);
        assertEquals(75.0, rowA.path("amountShare").asDouble(), 0.001);
        assertEquals(25.0, rowB.path("quantityShare").asDouble(), 0.001);
        assertEquals(25.0, rowB.path("amountShare").asDouble(), 0.001);
    }

    // ---------- 用例 3：全量菜品：零销量在场、已删除快照保留、筛选 ----------

    /**
     * 2020-01-15：在售菜 X 销量 5、停售菜 Y 零销量、菜 Z 有销量 2 后被删除：
     * X 排第一（至少在我们构造的三行中销量最高）、Y 以 zeroSales=true 出现且状态停售、
     * Z 以 DELETED 状态保留（分类为 null）；keyword 可筛出 Z（按快照名）；categoryId 筛选不包含已删除菜。
     */
    @Test
    void dishSalesIncludesZeroSalesAndDeletedDishes() throws Exception {
        Dish dishX = createDishInNewCategory("全量X在售菜", "10.00", DishStatus.ON_SALE);
        Dish dishY = createDishInNewCategory("全量Y停售菜", "10.00", DishStatus.OFF_SALE);
        Dish dishZ = createDishInNewCategory("全量Z删除菜", "10.00", DishStatus.ON_SALE);
        createPaidOrderWith(D4, dishX.getId(), 5, "CASH");
        createPaidOrderWith(D4, dishZ.getId(), 2, "CASH");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/dishes/" + dishZ.getId()))
                .andExpect(status().isOk());

        String rangeStart = D4.toString();
        JsonNode data = listData(get("/api/v1/reports/dish-sales")
                .param("startDate", rangeStart).param("endDate", rangeStart));
        JsonNode rowX = findByField(data, "dishId", dishX.getId().intValue());
        JsonNode rowY = findByField(data, "dishId", dishY.getId().intValue());
        JsonNode rowZ = findByField(data, "dishId", dishZ.getId().intValue());
        assertTrue(rowX != null && rowY != null && rowZ != null, "当前菜（含零销量）与已删除菜都必须返回");
        assertEquals(5, rowX.path("quantity").asInt());
        assertEquals("ON_SALE", rowX.path("dishStatus").asText());
        assertEquals(1, rowX.path("salesRank").asInt(), "销量最高的行排名应为 1");
        assertTrue(rowY.path("zeroSales").asBoolean(), "零销量菜品必须带 zeroSales 标记");
        assertEquals("OFF_SALE", rowY.path("dishStatus").asText());
        assertEquals("DELETED", rowZ.path("dishStatus").asText(), "已删除菜品状态返回 DELETED（仅报表字符串）");
        assertEquals(2, rowZ.path("quantity").asInt());
        assertTrue(rowZ.path("categoryId").isNull(), "已删除菜品不绑分类");
        assertEquals(2, rowZ.path("salesRank").asInt(), "销量 2 应排在销量 5 之后");

        // keyword=已删除菜名：按快照名模糊匹配
        JsonNode filtered = listData(get("/api/v1/reports/dish-sales")
                .param("startDate", rangeStart).param("endDate", rangeStart)
                .param("keyword", "全量Z"));
        assertEquals(1, filtered.size(), "keyword 只能筛出快照名匹配的已删除菜");
        assertEquals(dishZ.getId().intValue(), filtered.get(0).path("dishId").asInt());

        // categoryId 筛选：只返回该分类的当前菜（已删除菜没有分类，不出现）
        JsonNode byCategory = listData(get("/api/v1/reports/dish-sales")
                .param("startDate", rangeStart).param("endDate", rangeStart)
                .param("categoryId", dishX.getCategory().getId().toString()));
        assertTrue(indexOfField(byCategory, "dishId", dishX.getId().intValue()) >= 0, "同分类当前菜应返回");
        assertEquals(-1, indexOfField(byCategory, "dishId", dishZ.getId().intValue()), "已删除菜不参与分类筛选");
    }

    // ---------- 用例 4：支付方式构成：三种都在场、缺失补 0、占比正确 ----------

    /**
     * 2020-01-20：CASH 两单（20.00+30.00）、微信一单（50.00）：
     * CASH 2 笔 50.00 占比 66.67%，微信 1 笔 50.00 占比 33.33%，支付宝 0 笔 0.00。
     */
    @Test
    void paymentBreakdownReturnsAllThreeMethods() throws Exception {
        createPaidOrderOn(D5, "构成现金菜A", "10.00", 2, "CASH");
        createPaidOrderOn(D5, "构成现金菜B", "10.00", 3, "CASH");
        createPaidOrderOn(D5, "构成微信菜", "10.00", 5, "WECHAT_SIMULATED");

        JsonNode data = listData(get("/api/v1/reports/payment-breakdown")
                .param("startDate", D5.toString()).param("endDate", D5.toString()));
        JsonNode cash = findByField(data, "paymentMethod", "CASH");
        JsonNode wechat = findByField(data, "paymentMethod", "WECHAT_SIMULATED");
        JsonNode alipay = findByField(data, "paymentMethod", "ALIPAY_SIMULATED");
        assertEquals(2, cash.path("orderCount").asInt());
        assertEquals(50.0, cash.path("amount").asDouble(), 0.001);
        assertEquals(66.67, cash.path("orderShare").asDouble(), 0.001, "订单数占比：2/3");
        assertEquals(50.0, cash.path("amountShare").asDouble(), 0.001, "金额占比：50.00/100.00");
        assertEquals(33.33, wechat.path("orderShare").asDouble(), 0.001, "订单数占比：1/3");
        assertEquals(50.0, wechat.path("amountShare").asDouble(), 0.001, "金额占比：50.00/100.00");
        assertEquals(0, alipay.path("orderCount").asInt(), "没有数据的支付方式补 0");
        assertEquals(0.0, alipay.path("amountShare").asDouble(), 0.001);
    }

    // ---------- 用例 5：CASHIER 访问经营统计返回 403 ----------

    /**
     * /api/v1/reports/** 仅 ADMIN：用 CASHIER 身份访问月度汇总必须 403（权限由 SecurityConfig 强制）。
     */
    @Test
    void cashierCannotAccessAdminReports() throws Exception {
        mockMvc.perform(get("/api/v1/reports/monthly-summary").param("month", "2020-01")
                        .with(user("report-test-cashier").roles("CASHIER")))
                .andExpect(status().isForbidden());
    }

    // ---------- 用例 6：改名菜品用旧名搜索不得误标 DELETED（审计 #2） ----------

    /**
     * 菜品存在历史销量后改名（模拟管理员改菜名）：再用旧名搜索 dish-sales，
     * 不得把仍然存在的菜品标记为 DELETED（它只是当前名与搜索词不匹配）；
     * 当前名搜索应命中该菜且状态为 ON_SALE。
     */
    @Test
    void renamedDishWithOldKeywordNotMarkedDeleted() throws Exception {
        Dish dish = createDishInNewCategory("改名前的旧菜名", "10.00", DishStatus.ON_SALE);
        createPaidOrderWith(D6, dish.getId(), 3, "CASH");

        // 直接改库名（等价管理员改名），历史明细保留旧快照名
        dish.setName("改名后的新菜名");
        dishRepository.save(dish);

        String rangeStart = D6.toString();
        JsonNode oldNameSearch = listData(get("/api/v1/reports/dish-sales")
                .param("startDate", rangeStart).param("endDate", rangeStart)
                .param("keyword", "改名前的旧菜名"));
        assertEquals(0, oldNameSearch.size(),
                "存在的菜品用旧名搜索只能查不到，绝不能误标为 DELETED");

        JsonNode currentNameSearch = listData(get("/api/v1/reports/dish-sales")
                .param("startDate", rangeStart).param("endDate", rangeStart)
                .param("keyword", "改名后的新菜名"));
        assertEquals(1, currentNameSearch.size());
        assertEquals("ON_SALE", currentNameSearch.get(0).path("dishStatus").asText());
        assertEquals(3, currentNameSearch.get(0).path("quantity").asInt());
    }

    // ---------- 公共辅助方法 ----------

    /** GET 请求并返回响应 data。 */
    private JsonNode listData(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data");
    }

    /** 在数组里按字符串字段查找；返回 null 表示没有。 */
    private JsonNode findByField(JsonNode data, String field, String value) {
        for (JsonNode node : data) {
            if (node.path(field).asText().equals(value)) {
                return node;
            }
        }
        return null;
    }

    /** 在数组里按整数字段查找；返回 null 表示没有。 */
    private JsonNode findByField(JsonNode data, String field, int value) {
        for (JsonNode node : data) {
            if (node.path(field).asInt() == value) {
                return node;
            }
        }
        return null;
    }

    /** 在数组里按整数字段找位置；找不到返回 -1。 */
    private int indexOfField(JsonNode data, String field, int value) {
        for (int i = 0; i < data.size(); i++) {
            if (data.get(i).path(field).asInt() == value) {
                return i;
            }
        }
        return -1;
    }

    /** 在指定日期创建一笔已支付订单并把支付时间/账目日期改到该日。 */
    private void createPaidOrderOn(LocalDate date, String dishName, String price, int quantity, String paymentMethod)
            throws Exception {
        Dish dish = createDishInNewCategory(dishName, price, DishStatus.ON_SALE);
        createPaidOrderWith(date, dish.getId(), quantity, paymentMethod);
    }

    /** 指定日期、指定菜品与支付方式创建已支付订单（支付时间/账目日期改写）。 */
    private void createPaidOrderWith(LocalDate date, Long dishId, int quantity, String paymentMethod)
            throws Exception {
        DiningTable table = createTable("AD");
        Long orderId = openOrder(table.getId());
        postItem(orderId, dishId, quantity, null);
        checkout(orderId, paymentMethod);

        SalesOrder order = salesOrderRepository.findById(orderId).orElseThrow();
        order.setPaidAt(date.atTime(15, 0));
        salesOrderRepository.save(order);
        PaymentRecord payment = paymentRecordRepository.findByOrderId(orderId).orElseThrow();
        payment.setPaidAt(date.atTime(15, 0));
        paymentRecordRepository.save(payment);
        AccountEntry entry = accountEntryRepository.findByOrderId(orderId).orElseThrow();
        entry.setBusinessDate(date);
        accountEntryRepository.save(entry);
    }

    /** 在新分类下创建菜品（保证独立于演示数据）。 */
    private Dish createDishInNewCategory(String name, String price, DishStatus status) {
        DishCategory category = new DishCategory();
        category.setName("季度报表分类-" + name);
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

    /** 创建短桌号餐桌。 */
    private DiningTable createTable(String prefix) {
        DiningTable table = new DiningTable();
        table.setTableNo(prefix + (System.nanoTime() % 1_000_000_000L));
        table.setCapacity(4);
        table.setStatus(TableStatus.IDLE);
        return diningTableRepository.save(table);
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

    /** 无优惠、指定支付方式结账。 */
    private void checkout(Long orderId, String paymentMethod) throws Exception {
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\""
                                + paymentMethod + "\"}"))
                .andExpect(status().isOk());
    }
}
