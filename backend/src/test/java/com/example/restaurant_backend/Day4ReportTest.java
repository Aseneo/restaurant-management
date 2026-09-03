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
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第4天第三阶段：经营报表接口集成测试（文档 §8 与 §10 自动测试最低要求）。
 * 覆盖：每日营业额（区间概览/零收入日期补 0/缺日期与倒置 400）、
 * 热销菜品（只统计 PAID、数量/销售额排序、limit 默认与越界、删除菜品后仍按快照统计）。
 * 与日结测试相同，测试订单结账后把支付时间/账目日期改写到固定的干净日期，
 * 断言不会受开发库已有数据影响。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class Day4ReportTest {

    /** 干净日期：项目数据全部是 2026 年，这些日期绝无历史数据。 */
    private static final LocalDate REPORT_START = LocalDate.of(2020, 1, 1);
    private static final LocalDate REPORT_END = LocalDate.of(2020, 1, 3);
    private static final LocalDate TOP_DATE = LocalDate.of(2020, 1, 5);
    private static final LocalDate TIE_DATE = LocalDate.of(2020, 1, 10);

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

    // ---------- 用例 1：每日营业额：区间概览、零收入日期补 0、参数校验 ----------

    /**
     * 两天各一单已支付（共 30.00，都落到 2020-01-01），查询 2020-01-01~01-03：
     * 概览 totalPaidOrderCount=2/totalPaidAmount=30.00；01-01 有数据，01-02/01-03 补 0；
     * 只给开始日期（缺结束）返回 400；日期倒置返回 400。
     */
    @Test
    void dailyRevenueFillsZeroIncomeDaysAndTotals() throws Exception {
        Long orderA = createPaidOrder("D601A", "报表热销X", "10.00", 2);
        Long orderB = createPaidOrder("D601B", "报表热销X", "10.00", 1);
        moveOrderToDate(orderA, REPORT_START, 15, 0);
        moveOrderToDate(orderB, REPORT_START, 16, 0);

        mockMvc.perform(get("/api/v1/reports/daily-revenue")
                        .param("startDate", REPORT_START.toString())
                        .param("endDate", REPORT_END.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.startDate").value(REPORT_START.toString()))
                .andExpect(jsonPath("$.data.endDate").value(REPORT_END.toString()))
                .andExpect(jsonPath("$.data.totalPaidOrderCount").value(2))
                .andExpect(jsonPath("$.data.totalPaidAmount").value(30.0))
                .andExpect(jsonPath("$.data.records.length()").value(3))
                .andExpect(jsonPath("$.data.records[0].businessDate").value("2020-01-01"))
                .andExpect(jsonPath("$.data.records[0].paidOrderCount").value(2))
                .andExpect(jsonPath("$.data.records[0].paidAmount").value(30.0))
                .andExpect(jsonPath("$.data.records[1].businessDate").value("2020-01-02"))
                .andExpect(jsonPath("$.data.records[1].paidOrderCount").value(0))
                .andExpect(jsonPath("$.data.records[1].paidAmount").value(0.0))
                .andExpect(jsonPath("$.data.records[2].businessDate").value("2020-01-03"))
                .andExpect(jsonPath("$.data.records[2].paidAmount").value(0.0));

        // 局部区间（两天都无收入）：概览与逐日都是 0
        mockMvc.perform(get("/api/v1/reports/daily-revenue")
                        .param("startDate", "2020-01-02")
                        .param("endDate", "2020-01-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalPaidOrderCount").value(0))
                .andExpect(jsonPath("$.data.totalPaidAmount").value(0.0))
                .andExpect(jsonPath("$.data.records.length()").value(2))
                .andExpect(jsonPath("$.data.records[0].paidAmount").value(0.0));

        // 缺一个日期 → 400（合同：两个日期必填）
        mockMvc.perform(get("/api/v1/reports/daily-revenue")
                        .param("startDate", "2020-01-02"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("开始日期和结束日期不能为空"));

        // 日期倒置 → 400
        mockMvc.perform(get("/api/v1/reports/daily-revenue")
                        .param("startDate", "2020-01-03")
                        .param("endDate", "2020-01-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("开始日期不能晚于结束日期"));
    }

    // ---------- 用例 2：热销菜品：只统计 PAID、排序与 limit、删除后快照 ----------

    /**
     * 两单已支付：X 共 5 份(50.00)、Y 共 3 份(15.00)；
     * 另有一张 OPEN 订单点了 99 份 X（未结账），绝不能进榜单；
     * 验证默认返回两条且 X 在前；limit=1 只返回第一名；limit 越界 400；
     * 删除菜品 X 后榜单仍显示快照菜名与数量。
     */
    @Test
    void topDishesOnlyPaidOrdersSortedAndLimited() throws Exception {
        Dish dishX = createDish("报表热销X", "10.00", DishStatus.ON_SALE);
        Dish dishY = createDish("报表热销Y", "5.00", DishStatus.ON_SALE);

        Long orderA = createPaidOrderWithItems("D602A",
                List.of(new ItemSpec(dishX, 3), new ItemSpec(dishY, 1)));
        Long orderB = createPaidOrderWithItems("D602B",
                List.of(new ItemSpec(dishX, 2), new ItemSpec(dishY, 2)));

        // OPEN 订单（不结账）：99 份 X，数量最大，若被统计榜首就错了——它必须被 PAID 过滤掉
        DiningTable tableC = createTable("D602C");
        Long openOrderId = openOrder(tableC.getId());
        postItem(openOrderId, dishX.getId(), 99, null);

        moveOrderToDate(orderA, TOP_DATE, 15, 0);
        moveOrderToDate(orderB, TOP_DATE, 16, 0);

        mockMvc.perform(get("/api/v1/reports/top-dishes")
                        .param("startDate", TOP_DATE.toString())
                        .param("endDate", TOP_DATE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].dishId").value(dishX.getId().intValue()))
                .andExpect(jsonPath("$.data[0].dishName").value("报表热销X"))
                .andExpect(jsonPath("$.data[0].quantity").value(5))
                .andExpect(jsonPath("$.data[0].salesAmount").value(50.0))
                .andExpect(jsonPath("$.data[1].dishName").value("报表热销Y"))
                .andExpect(jsonPath("$.data[1].quantity").value(3))
                .andExpect(jsonPath("$.data[1].salesAmount").value(15.0));

        // limit=1 只返回第一名
        mockMvc.perform(get("/api/v1/reports/top-dishes")
                        .param("startDate", TOP_DATE.toString())
                        .param("endDate", TOP_DATE.toString())
                        .param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].dishName").value("报表热销X"));

        // limit 越界（0 和 21）→ 400
        mockMvc.perform(get("/api/v1/reports/top-dishes")
                        .param("startDate", TOP_DATE.toString())
                        .param("endDate", TOP_DATE.toString())
                        .param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("limit 必须在 1—20 之间"));
        mockMvc.perform(get("/api/v1/reports/top-dishes")
                        .param("startDate", TOP_DATE.toString())
                        .param("endDate", TOP_DATE.toString())
                        .param("limit", "21"))
                .andExpect(status().isBadRequest());

        // 删除菜品 X：榜单仍按快照显示菜名与销量（不关联当前 dish 表）
        mockMvc.perform(delete("/api/v1/dishes/" + dishX.getId()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/reports/top-dishes")
                        .param("startDate", TOP_DATE.toString())
                        .param("endDate", TOP_DATE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].dishName").value("报表热销X"))
                .andExpect(jsonPath("$.data[0].quantity").value(5));
    }

    // ---------- 用例 3：热销菜品：数量相同时按销售额降序 ----------

    /**
     * 两道菜各卖 2 份，单价不同（20.00 vs 10.00）——数量并列时必须销售额高的在前。
     */
    @Test
    void topDishesTieBreaksBySalesAmountDesc() throws Exception {
        Dish highPrice = createDish("并列高分值菜", "10.00", DishStatus.ON_SALE);
        Dish lowPrice = createDish("并列低分值菜", "5.00", DishStatus.ON_SALE);
        Long orderId = createPaidOrderWithItems("D603A",
                List.of(new ItemSpec(highPrice, 2), new ItemSpec(lowPrice, 2)));
        moveOrderToDate(orderId, TIE_DATE, 15, 0);

        mockMvc.perform(get("/api/v1/reports/top-dishes")
                        .param("startDate", TIE_DATE.toString())
                        .param("endDate", TIE_DATE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].dishName").value("并列高分值菜"))
                .andExpect(jsonPath("$.data[0].salesAmount").value(20.0))
                .andExpect(jsonPath("$.data[1].dishName").value("并列低分值菜"))
                .andExpect(jsonPath("$.data[1].salesAmount").value(10.0));
    }

    // ---------- 公共辅助方法 ----------

    /** 下单明细规格：菜 + 数量。 */
    private record ItemSpec(Dish dish, int quantity) {
    }

    /** 开台→点菜（单菜）→结账，返回订单 ID。 */
    private Long createPaidOrder(String tableNo, String dishName, String price, int quantity) throws Exception {
        Dish dish = createDish(dishName, price, DishStatus.ON_SALE);
        return createPaidOrderWithItems(tableNo, List.of(new ItemSpec(dish, quantity)));
    }

    /** 开台→逐项点菜→结账，返回订单 ID。 */
    private Long createPaidOrderWithItems(String tableNo, List<ItemSpec> specs) throws Exception {
        DiningTable table = createTable(tableNo);
        Long orderId = openOrder(table.getId());
        for (ItemSpec spec : specs) {
            postItem(orderId, spec.dish().getId(), spec.quantity(), null);
        }
        checkout(orderId);
        return orderId;
    }

    /** 把已支付订单的 paidAt、支付记录 paidAt、账目 businessDate 改写到指定日期。 */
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
        category.setName("报表测试分类-" + name);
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
