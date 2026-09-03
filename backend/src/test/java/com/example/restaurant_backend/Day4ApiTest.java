package com.example.restaurant_backend;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.repository.AccountEntryRepository;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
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

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第4天第一阶段接口集成测试（文档 §6 与 §10 自动测试最低要求：菜品删除、历史订单、收入账目）。
 * 测试方式与 OrderApiTest 一致：@SpringBootTest + MockMvc 走真实 Controller → Service → Repository → MySQL，
 * 类上 @Transactional 让每个用例结束自动回滚，不向开发库残留数据；
 * 数据全部自建（分类/菜品/餐桌），不依赖演示数据是否存在。
 * 断言技巧：历史列表/账目列表可能混有演示或手工数据，因此用"按 id/订单号在结果中查找"断言，
 * 而不是断言列表总长度，保证测试对既有数据免疫、可重复运行。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class Day4ApiTest {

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
    private AccountEntryRepository accountEntryRepository;
    @Autowired
    private ObjectMapper objectMapper;

    // ---------- 用例 1：菜品删除成功，重复删除 404 ----------

    /**
     * DELETE /api/v1/dishes/{id}：删除后菜品从库中消失、返回统一响应（data 为 null）；
     * 重复删除同一道菜返回 404。
     */
    @Test
    void deleteDishRemovesFromMenuAndRepeatReturns404() throws Exception {
        Dish dish = createDish("待删除测试菜", "12.00", DishStatus.ON_SALE);

        mockMvc.perform(delete("/api/v1/dishes/" + dish.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value(nullValue()));

        assertTrue(dishRepository.findById(dish.getId()).isEmpty(), "删除后菜品必须不存在，收银菜单不再出现");

        mockMvc.perform(delete("/api/v1/dishes/" + dish.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("菜品不存在：" + dish.getId()));
    }

    // ---------- 用例 2：删除菜谱不影响已支付订单的明细快照 ----------

    /**
     * 已支付订单引用的菜品被删除后，订单详情仍显示下单时的菜名和单价快照，
     * 金额与支付/账目均不受影响（文档 §4.1：删除菜品不得级联删除历史订单明细）。
     */
    @Test
    void deleteDishKeepsPaidOrderSnapshot() throws Exception {
        DiningTable table = createTable("D401");
        Dish dish = createDish("快照测试菜", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 2, null);
        checkout(orderId);

        mockMvc.perform(delete("/api/v1/dishes/" + dish.getId()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.items[0].dishId").value(dish.getId().intValue()))
                .andExpect(jsonPath("$.data.items[0].dishName").value("快照测试菜"))
                .andExpect(jsonPath("$.data.items[0].unitPrice").value(10.0))
                .andExpect(jsonPath("$.data.items[0].subtotalAmount").value(20.0));
    }

    // ---------- 用例 3：历史订单组合筛选 + 倒序 + 日期倒置校验 ----------

    /**
     * 构造 PAID / OPEN / VOIDED 三种状态订单各一个，验证：
     * 按状态、餐桌、订单号筛选结果正确；日期范围包含首尾；三单按开台时间倒序；
     * PAID 列表项带 paymentMethod/paymentStatus，OPEN 列表项两者为 null（无支付记录）；
     * startDate > endDate 返回 400。
     */
    @Test
    void historyListCombinedFilterOrderingAndDateValidation() throws Exception {
        DiningTable tableA = createTable("D402A");
        DiningTable tableB = createTable("D402B");
        DiningTable tableC = createTable("D402C");
        Dish dish = createDish("历史筛选测试菜", "10.00", DishStatus.ON_SALE);

        Long paidOrderId = openOrder(tableA.getId());
        postItem(paidOrderId, dish.getId(), 2, null);
        checkout(paidOrderId);

        Long openOrderId = openOrder(tableB.getId());
        postItem(openOrderId, dish.getId(), 1, null);

        Long voidedOrderId = openOrder(tableC.getId());
        voidOrder(voidedOrderId);

        String today = LocalDate.now().toString();

        // 1. 全部订单（不带条件）：三单都在，且按 openedAt 倒序——最后开台的作废单在最前
        JsonNode all = listData(get("/api/v1/orders"));
        assertNotNull(findOrder(all, paidOrderId), "全部列表应包含已支付订单");
        assertNotNull(findOrder(all, openOrderId), "全部列表应包含 OPEN 订单");
        assertNotNull(findOrder(all, voidedOrderId), "全部列表应包含作废订单");
        assertEquals(voidedOrderId.intValue(), all.get(0).path("id").asInt(),
                "列表必须按开台时间倒序，最后开台的订单在最前");

        // 2. 按状态 PAID：只剩已支付单；其列表项带支付方式和支付状态
        JsonNode paidOnly = listData(get("/api/v1/orders").param("status", "PAID"));
        JsonNode paidItem = findOrder(paidOnly, paidOrderId);
        assertNotNull(paidItem, "按 PAID 筛选必须命中已支付订单");
        assertEquals("CASH", paidItem.path("paymentMethod").asText(), "支付方式必须随支付记录返回");
        assertEquals("SUCCESS", paidItem.path("paymentStatus").asText(), "支付状态必须随支付记录返回");
        assertNull(findOrder(paidOnly, openOrderId), "OPEN 订单不能出现在 PAID 筛选结果里");
        assertNull(findOrder(paidOnly, voidedOrderId), "VOIDED 订单不能出现在 PAID 筛选结果里");

        // 3. 按餐桌：只命中该桌订单
        JsonNode byTable = listData(get("/api/v1/orders").param("tableId", tableA.getId().toString()));
        assertNotNull(findOrder(byTable, paidOrderId), "按餐桌筛选应命中该桌订单");
        assertNull(findOrder(byTable, openOrderId), "其他餐桌的订单不得出现");

        // 4. 按订单号（精确值）：只命中该单
        String paidOrderNo = salesOrderRepository.findById(paidOrderId).orElseThrow().getOrderNo();
        JsonNode byOrderNo = listData(get("/api/v1/orders").param("orderNo", paidOrderNo));
        assertNotNull(findOrder(byOrderNo, paidOrderId), "按订单号筛选必须命中对应订单");
        assertNull(findOrder(byOrderNo, openOrderId), "其他订单号不得出现");

        // 5. 日期范围（只给开始日 / 只给结束日 / 都给）：今天开台的三单都应命中（首尾日期包含当天）
        JsonNode byStart = listData(get("/api/v1/orders").param("startDate", today));
        assertNotNull(findOrder(byStart, paidOrderId), "只有开始日期时也该命中");
        JsonNode byEnd = listData(get("/api/v1/orders").param("endDate", today));
        assertNotNull(findOrder(byEnd, paidOrderId), "只有结束日期时也该命中");
        JsonNode byRange = listData(get("/api/v1/orders")
                .param("startDate", today).param("endDate", today));
        assertNotNull(findOrder(byRange, paidOrderId), "结束日期当天开台的订单必须命中（漏一天的常见错误）");
        assertNotNull(findOrder(byRange, voidedOrderId), "日期范围必须包含结束日期当天");

        // 6. OPEN 订单列表项：没有支付记录，支付字段必须为 null 而不是空字符串或假值
        JsonNode openItem = findOrder(all, openOrderId);
        assertNotNull(openItem);
        assertTrue(openItem.path("paymentMethod").isNull(), "OPEN 订单没有支付方式");
        assertTrue(openItem.path("paymentStatus").isNull(), "OPEN 订单没有支付状态");

        // 7. 日期倒置：开始日期晚于结束日期返回 400
        String tomorrow = LocalDate.now().plusDays(1).toString();
        mockMvc.perform(get("/api/v1/orders")
                        .param("startDate", tomorrow).param("endDate", today))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("开始日期不能晚于结束日期"));
    }

    // ---------- 用例 4：收入账目按营业日期和订单号查询 ----------

    /**
     * 结账生成一条账目后验证：全部账目、按营业日期、按订单号三种查询都能命中；
     * 响应内 orderNo 按 orderId 追溯返回；不存在的订单号或昨天的营业日期返回空列表（不是 404）。
     */
    @Test
    void accountEntriesFilteredByBusinessDateAndOrderNo() throws Exception {
        DiningTable table = createTable("D403");
        Dish dish = createDish("账目筛选测试菜", "10.00", DishStatus.ON_SALE);
        Long orderId = openOrder(table.getId());
        postItem(orderId, dish.getId(), 3, null);
        checkout(orderId);

        String orderNo = salesOrderRepository.findById(orderId).orElseThrow().getOrderNo();
        Long entryOrderId = accountEntryRepository.findByOrderId(orderId).orElseThrow().getOrderId();
        String today = LocalDate.now().toString();

        // 1. 全部账目：包含本单，并携带追溯出的订单号（账目表本身只存 orderId）
        JsonNode all = listData(get("/api/v1/account-entries"));
        assertEquals(orderNo, findEntry(all, entryOrderId).path("orderNo").asText(),
                "账目响应必须携带 orderNo，且与订单表一致");
        assertEquals(30.0, findEntry(all, entryOrderId).path("amount").asDouble(), 0.001,
                "账目金额必须等于结账实收金额");

        // 2. 按营业日期（结账日期=今天，且 createdAt 倒序时本单必定是第一条）
        mockMvc.perform(get("/api/v1/account-entries").param("businessDate", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].orderNo").value(orderNo))
                .andExpect(jsonPath("$.data[0].businessDate").value(today));

        // 3. 按订单号
        mockMvc.perform(get("/api/v1/account-entries").param("orderNo", orderNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].orderNo").value(orderNo))
                .andExpect(jsonPath("$.data[0].orderId").value(orderId.intValue()));

        // 4. 不存在的订单号 → 空列表（筛选无结果，不是 404）
        mockMvc.perform(get("/api/v1/account-entries").param("orderNo", "SO99999999999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());

        // 5. 昨天的营业日期：结果全部是昨天入账的账目，且不含本单（本单结账日期是今天）。
        //    注意：不假设"昨天没有数据"——开发库可能已有历史账目，只断言"不包含本单+日期过滤正确"。
        String yesterday = LocalDate.now().minusDays(1).toString();
        JsonNode yesterdayData = listData(get("/api/v1/account-entries").param("businessDate", yesterday));
        assertNull(findEntry(yesterdayData, entryOrderId), "其他营业日期的账目不得出现在今天的筛选里");
        for (JsonNode node : yesterdayData) {
            assertEquals(yesterday, node.path("businessDate").asText(),
                    "按营业日期筛选，每条结果都必须属于该日期");
        }
    }

    // ---------- 用例 5：非法日期格式 / 非法状态值由 Spring 转 400 ----------

    /**
     * 日期不是 yyyy-MM-dd、状态不是 OPEN/PAID/VOIDED 时返回 400：
     * 参数校验失败不会落到 500，前端能拿到明确错误码。
     */
    @Test
    void invalidDateAndStatusParamsReturn400() throws Exception {
        mockMvc.perform(get("/api/v1/orders").param("startDate", "2026/09/03"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/orders").param("status", "PAIDED"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/account-entries").param("businessDate", "not-a-date"))
                .andExpect(status().isBadRequest());
    }

    // ---------- 用例 6：不存在的请求地址返回统一 404 ----------

    /**
     * 未定义的 URL 不属于服务器内部故障，应返回统一结构的 404，方便前端区分地址写错和后端异常。
     */
    @Test
    void unknownPathReturnsUnified404() throws Exception {
        mockMvc.perform(get("/api/v1/not-existing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("请求地址不存在"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    // ---------- 公共辅助方法 ----------

    /** 发送 GET 请求并返回响应中的 data 数组（列表查询共用）。 */
    private JsonNode listData(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data");
    }

    /** 在订单列表 data 数组中按 id 查找；找不到返回 null。 */
    private JsonNode findOrder(JsonNode data, long orderId) {
        if (!data.isArray()) {
            return null;
        }
        for (JsonNode node : data) {
            if (node.path("id").asLong() == orderId) {
                return node;
            }
        }
        return null;
    }

    /** 在账目列表 data 数组中按 orderId 查找；找不到返回 null。 */
    private JsonNode findEntry(JsonNode data, long orderId) {
        if (!data.isArray()) {
            return null;
        }
        for (JsonNode node : data) {
            if (node.path("orderId").asLong() == orderId) {
                return node;
            }
        }
        return null;
    }

    /** 创建一张 IDLE 餐桌并返回。 */
    private DiningTable createTable(String tableNo) {
        DiningTable table = new DiningTable();
        table.setTableNo(tableNo);
        table.setCapacity(4);
        table.setStatus(TableStatus.IDLE);
        return diningTableRepository.save(table);
    }

    /** 创建一道指定价格的在售菜品（挂靠新建分类，独立于演示数据）。 */
    private Dish createDish(String name, String price, DishStatus status) {
        DishCategory category = new DishCategory();
        category.setName("第4天测试分类-" + name);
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

    /** 添加明细并断言成功；remark 为 null 时不传该字段。 */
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

    /** 作废 OPEN 订单。 */
    private void voidOrder(Long orderId) throws Exception {
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"测试作废\"}"))
                .andExpect(status().isOk());
    }
}
