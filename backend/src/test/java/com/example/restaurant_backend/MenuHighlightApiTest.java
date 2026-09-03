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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 追加开发第二优先级：菜品图片/推荐字段 与 菜单亮点接口（GET /api/v1/menu/highlights）。
 * 覆盖文档 §6.1/§6.2 与 §11 要求：
 * 字段新增/编辑/查询返回正确、旧数据（推荐值为 null）兼容返回 false；
 * 亮点只统计近 30 个自然日 PAID 订单、推荐优先、销量降序、数量相同按菜品 ID 升序、
 * 非推荐且零销量的菜不出现、limit 默认/越界、CASHIER 可访问。
 * 统计口径测试通过"把已支付订单的支付时间改写到指定日期"构造近 30 天/超 30 天两个区间，
 * 断言不依赖开发库已有数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class MenuHighlightApiTest {

    /** 30 天窗口外的测试日期（当前年份无业务数据的旧日期）。 */
    private static final LocalDate OLD_DATE = LocalDate.of(2020, 1, 5);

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

    // ---------- 用例 1：菜品新增/编辑/查询返回 imageUrl 与 recommended ----------

    /**
     * 通过接口新增带图片与推荐标记的菜、编辑改成另一个值，列表查询也能读到；
     * 旧数据兼容：推荐字段为 null 的历史菜品在响应中安全补 false（而不是 null）。
     */
    @Test
    void dishImageAndRecommendedFieldsSavedAndReturned() throws Exception {
        // 独立创建分类，避免依赖演示数据的具体 ID
        DishCategory category = new DishCategory();
        category.setName("图片推荐测试分类-" + System.nanoTime());
        category.setSortNo(99);
        category.setEnabled(true);
        DishCategory savedCategory = dishCategoryRepository.save(category);

        // 新增：带图片、推荐 true
        mockMvc.perform(post("/api/v1/dishes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + savedCategory.getId() + ",\"name\":\"图片推荐测试菜\",\"salePrice\":\"20.00\","
                                + "\"status\":\"ON_SALE\",\"description\":\"配图\","
                                + "\"imageUrl\":\"/dishes/pic.webp\",\"recommended\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl").value("/dishes/pic.webp"))
                .andExpect(jsonPath("$.data.recommended").value(true));

        Dish saved = dishRepository.findAll().stream()
                .filter(d -> "图片推荐测试菜".equals(d.getName()))
                .findFirst().orElseThrow();
        Long id = saved.getId();

        // 编辑：改图片、取消推荐
        mockMvc.perform(put("/api/v1/dishes/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + savedCategory.getId() + ",\"name\":\"图片推荐测试菜\","
                                + "\"salePrice\":\"22.00\",\"status\":\"ON_SALE\",\"description\":\"改过\","
                                + "\"imageUrl\":\"/dishes/pic2.webp\",\"recommended\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl").value("/dishes/pic2.webp"))
                .andExpect(jsonPath("$.data.recommended").value(false));

        // 列表查询也能读到
        mockMvc.perform(get("/api/v1/dishes").param("keyword", "图片推荐测试菜"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].imageUrl").value("/dishes/pic2.webp"))
                .andExpect(jsonPath("$.data[0].recommended").value(false));

        // 旧数据兼容：直接落库推荐值为 null 的菜，查询时必须补 false 而不是 null
        Dish legacy = createDishEntity("旧数据兼容菜", "10.00", DishStatus.ON_SALE, null, null);
        JsonNode legacyList = listData(get("/api/v1/dishes").param("keyword", "旧数据兼容菜"));
        int legacyIdx = indexOfField(legacyList, "id", legacy.getId());
        assertTrue(legacyIdx >= 0, "列表中必须能找到旧数据菜");
        JsonNode legacyNode = legacyList.get(legacyIdx);
        assertTrue(legacyNode.path("recommended").isBoolean(), "旧数据推荐值为空时必须返回布尔 false 而不是 null");
        assertEquals(false, legacyNode.path("recommended").asBoolean());

        // 图片地址校验（审计 #3）：非法地址 400；站内相对路径与 http(s) 地址 200；空 200
        mockMvc.perform(post("/api/v1/dishes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + savedCategory.getId() + ",\"name\":\"非法图片菜\",\"salePrice\":\"10.00\","
                                + "\"status\":\"ON_SALE\",\"imageUrl\":\"ftp://example.com/x.webp\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("图片地址必须是站内相对路径（/dishes/...）或以 http(s):// 开头的地址"));
        mockMvc.perform(post("/api/v1/dishes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + savedCategory.getId() + ",\"name\":\"合法图片菜\",\"salePrice\":\"10.00\","
                                + "\"status\":\"ON_SALE\",\"imageUrl\":\"https://cdn.example.com/a.webp\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl").value("https://cdn.example.com/a.webp"));
    }

    // ---------- 用例 2：推荐优先（推荐菜零销量也出现，排在最前） ----------

    /**
     * 推荐菜 R（近 30 天零销量）必须出现在人气菜 S 之前；R 销量 0、S 销量 10。
     * 开发库可能已有演示菜品的近期销量，因此用"按 ID 找位置比较先后"断言，与既有数据无关。
     */
    @Test
    void highlightsRecommendedFirstEvenWithZeroSales() throws Exception {
        Dish recommended = createDishEntity("亮点推荐菜", "28.00", DishStatus.ON_SALE, null, true);
        Dish popular = createDishEntity("亮点人气菜", "10.00", DishStatus.ON_SALE, null, false);
        createPaidOrderWithQuantity(popular.getId(), 10, LocalDate.now());

        JsonNode data = listData(get("/api/v1/menu/highlights").param("limit", "12"));
        int recIdx = indexOf(data, recommended.getId());
        int popIdx = indexOf(data, popular.getId());
        assertTrue(recIdx >= 0 && popIdx >= 0, "推荐菜与有人气菜都应出现在亮点里");
        assertTrue(recIdx < popIdx, "店长推荐优先，即使它零销量");
        assertEquals(0, data.get(recIdx).path("recentSalesQuantity").asInt(), "推荐菜零销量也必须出现");
        assertEquals(10, data.get(popIdx).path("recentSalesQuantity").asInt());
    }

    // ---------- 用例 3：只统计近30天 PAID；排序数量降序、同数量按菜品 ID 升序 ----------

    /**
     * 构造：B 销量50、A 销量20、F 销量20、C 仅 40 天前有销量 99、D 只有 OPEN 订单 99 份、E 零销量非推荐。
     * 预期：B、A、F 出现（B 第一；A/F 数量相同按 ID 升序，A 先创建 ID 更小）；C、D、E 不出现。
     * 开发库演示菜品的近期销量远低于 20，不会干扰排名，但断言仍按 ID 查找位置，保证与既有数据无关。
     */
    @Test
    void highlightsOnlyPaidWithin30DaysWithStableSort() throws Exception {
        Dish a = createDishEntity("亮点菜A", "10.00", DishStatus.ON_SALE, null, false);
        Dish b = createDishEntity("亮点菜B", "10.00", DishStatus.ON_SALE, null, false);
        Dish c = createDishEntity("亮点菜C", "10.00", DishStatus.ON_SALE, null, false);
        Dish d = createDishEntity("亮点菜D", "10.00", DishStatus.ON_SALE, null, false);
        Dish e = createDishEntity("亮点菜E", "10.00", DishStatus.ON_SALE, null, false);
        Dish f = createDishEntity("亮点菜F", "10.00", DishStatus.ON_SALE, null, false);

        createPaidOrderWithQuantity(b.getId(), 50, LocalDate.now());
        createPaidOrderWithQuantity(a.getId(), 20, LocalDate.now());
        createPaidOrderWithQuantity(f.getId(), 20, LocalDate.now());
        // C 的销量发生在 40 天前（2020-01-05），超出 30 天窗口
        createPaidOrderWithQuantity(c.getId(), 99, OLD_DATE);
        // D 只有 OPEN 订单（未结账 99 份），绝不能统计
        createOpenOrderWithItem(d.getId(), 99);

        JsonNode data = listData(get("/api/v1/menu/highlights").param("limit", "12"));
        int idxA = indexOf(data, a.getId());
        int idxB = indexOf(data, b.getId());
        int idxF = indexOf(data, f.getId());
        assertTrue(idxA >= 0 && idxB >= 0 && idxF >= 0, "B、A、F 三道有人气菜必须出现");
        assertEquals(-1, indexOf(data, c.getId()), "40 天前的销量不能进入近 30 天统计");
        assertEquals(-1, indexOf(data, d.getId()), "未结账 OPEN 订单的菜不能统计");
        assertEquals(-1, indexOf(data, e.getId()), "零销量且非推荐的菜不应出现");

        assertTrue(idxB < idxA && idxB < idxF, "销量最高的 B 应排第一");
        assertEquals(50, data.get(idxB).path("recentSalesQuantity").asInt());
        assertEquals(20, data.get(idxA).path("recentSalesQuantity").asInt());
        assertEquals(20, data.get(idxF).path("recentSalesQuantity").asInt());
        assertTrue(idxA < idxF, "数量相同时按菜品 ID 升序（A 先创建、ID 更小）");
    }

    // ---------- 用例 4：limit 默认 6、范围 1—12、越界 400 ----------

    /**
     * limit=1 只返回一条（不关心是哪条，开发库可能有真实亮点数据）；
     * limit 不传与 limit=0/13 分别走默认与 400；limit=12 下本测试的菜必须出现且销量正确。
     */
    @Test
    void highlightsLimitDefaultAndValidation() throws Exception {
        Dish a = createDishEntity("亮点limit菜A", "10.00", DishStatus.ON_SALE, null, false);
        Dish b = createDishEntity("亮点limit菜B", "10.00", DishStatus.ON_SALE, null, false);
        createPaidOrderWithQuantity(a.getId(), 40, LocalDate.now());
        createPaidOrderWithQuantity(b.getId(), 30, LocalDate.now());

        mockMvc.perform(get("/api/v1/menu/highlights").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(get("/api/v1/menu/highlights"))
                .andExpect(status().isOk());

        JsonNode data = listData(get("/api/v1/menu/highlights").param("limit", "12"));
        int idxA = indexOf(data, a.getId());
        assertTrue(idxA >= 0, "limit=12 时本测试菜应出现");
        assertEquals(40, data.get(idxA).path("recentSalesQuantity").asInt());

        mockMvc.perform(get("/api/v1/menu/highlights").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("limit 必须在 1—12 之间"));
        mockMvc.perform(get("/api/v1/menu/highlights").param("limit", "13"))
                .andExpect(status().isBadRequest());
    }

    // ---------- 用例 5：CASHIER 角色可访问亮点接口 ----------

    /**
     * 安全规则（§9）要求 highlights 允许 ADMIN/CASHIER：用 CASHIER 身份显式覆盖默认 ADMIN 验证。
     */
    @Test
    void cashierCanAccessHighlights() throws Exception {
        createDishEntity("亮点收银员菜", "10.00", DishStatus.ON_SALE, null, true);
        mockMvc.perform(get("/api/v1/menu/highlights")
                        .with(user("business-test-cashier").roles("CASHIER")))
                .andExpect(status().isOk());
    }

    // ---------- 公共辅助方法 ----------

    /** 发送 GET 并返回响应中的 data。 */
    private JsonNode listData(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data");
    }

    /** 在数组里按"菜品 ID 字段（dishId）"查找位置；找不到返回 -1。 */
    private int indexOf(JsonNode data, long dishId) {
        return indexOfField(data, "dishId", dishId);
    }

    /** 在数组里按任意 ID 字段名查找位置（/dishes 列表叫 id，/menu/highlights 叫 dishId）。 */
    private int indexOfField(JsonNode data, String field, long id) {
        for (int i = 0; i < data.size(); i++) {
            if (data.get(i).path(field).asLong() == id) {
                return i;
            }
        }
        return -1;
    }

    /** 直接落库创建菜品（可控制 imageUrl/recommended 为空，模拟旧数据）。 */
    private Dish createDishEntity(String name, String price, DishStatus status,
                                  String imageUrl, Boolean recommended) {
        DishCategory category = new DishCategory();
        category.setName("亮点测试分类-" + name);
        category.setSortNo(99);
        category.setEnabled(true);
        DishCategory savedCategory = dishCategoryRepository.save(category);

        Dish dish = new Dish();
        dish.setCategory(savedCategory);
        dish.setName(name);
        dish.setSalePrice(new BigDecimal(price));
        dish.setStatus(status);
        dish.setDescription(null);
        dish.setImageUrl(imageUrl);
        dish.setRecommended(recommended);
        return dishRepository.save(dish);
    }

    /** 开台→点菜→结账→把支付时间改到指定日期，制造"某日期有销量"的 PAID 订单。 */
    private void createPaidOrderWithQuantity(Long dishId, int quantity, LocalDate paidDate) throws Exception {
        DiningTable table = createTable("HL");
        Long orderId = openOrder(table.getId());
        postItem(orderId, dishId, quantity, null);
        checkout(orderId);

        SalesOrder order = salesOrderRepository.findById(orderId).orElseThrow();
        order.setPaidAt(paidDate.atTime(15, 0));
        salesOrderRepository.save(order);
        PaymentRecord payment = paymentRecordRepository.findByOrderId(orderId).orElseThrow();
        payment.setPaidAt(paidDate.atTime(15, 0));
        paymentRecordRepository.save(payment);
        AccountEntry entry = accountEntryRepository.findByOrderId(orderId).orElseThrow();
        entry.setBusinessDate(paidDate);
        accountEntryRepository.save(entry);
    }

    /** 开台→点菜但不结账：制造只存在于 OPEN 订单的菜（不该被统计）。 */
    private void createOpenOrderWithItem(Long dishId, int quantity) throws Exception {
        DiningTable table = createTable("HLO");
        Long orderId = openOrder(table.getId());
        postItem(orderId, dishId, quantity, null);
    }

    /** 创建一张 IDLE 餐桌（桌号受 20 字符上限约束，用短前缀+序号后缀）。 */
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

    /** 无优惠现金结账。 */
    private void checkout(Long orderId) throws Exception {
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isOk());
    }
}
