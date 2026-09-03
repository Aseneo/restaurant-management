package com.example.restaurant_backend;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.example.restaurant_backend.dto.SubmitOrderItemRequest;
import com.example.restaurant_backend.dto.SubmitOrderRequest;
import com.example.restaurant_backend.dto.TableRequest;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.SalesOrderItemRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import com.example.restaurant_backend.service.OrderService;
import com.example.restaurant_backend.service.TableService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 追加开发第三优先级：桌台管理接口集成测试（文档 §7 与 §11）。
 * 覆盖：管理员创建/编辑（含默认值）、桌号唯一与容量/区域校验、
 * 停用保护（使用中的桌台不能停用）、停用桌台开台/整单提交被拒、
 * 收银员看不到停用桌台且不能写、旧数据（area/enabled 为空）补默认。
 * 与既有测试一致：默认 ADMIN + 合法 CSRF（@Import），收银员场景用显式 user 覆盖。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class TableManagementApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private SalesOrderRepository salesOrderRepository;
    @Autowired
    private SalesOrderItemRepository salesOrderItemRepository;
    @Autowired
    private DishCategoryRepository dishCategoryRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private TableService tableService;
    @Autowired
    private OrderService orderService;

    // ---------- 用例 1：管理员创建桌台：字段保存、默认值、校验 ----------

    /**
     * 创建带区域/启用的桌台成功（状态固定 IDLE、不可由请求指定）；
     * enabled 省略按 true；空桌号、缺区域、容量 0/51、桌号超长均 400。
     */
    @Test
    void adminCreatesTableWithDefaultsAndValidation() throws Exception {
        // 正常创建：enabled 省略 → 默认 true
        MvcResult created = mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A08\",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tableNo").value("A08"))
                .andExpect(jsonPath("$.data.capacity").value(4))
                .andExpect(jsonPath("$.data.area").value("大厅"))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.status").value("IDLE"))
                .andReturn();
        Long id = objectMapper.readTree(created.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();

        // 桌号带首尾空格：应被 trim 保存
        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"  A09  \",\"capacity\":6,\"area\":\"包厢\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tableNo").value("A09"))
                .andExpect(jsonPath("$.data.enabled").value(false));

        // 空桌号 / 缺区域 / 非法容量 / 桌号超长
        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"   \",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A10\",\"capacity\":4}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("区域不能为空"));
        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A11\",\"capacity\":0,\"area\":\"大厅\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("容量最少为 1"));
        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A12\",\"capacity\":51,\"area\":\"大厅\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("容量最多为 50"));
        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"ABCDEFGHIJKLMNOPQRSTU\",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- 用例 2：桌号重复被拒绝 ----------

    /**
     * 创建桌台后再用同一桌号创建：400（提示明确）；编辑时允许保留自己的桌号。
     */
    @Test
    void duplicateTableNoRejected() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A20\",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isOk())
                .andReturn();
        Long id = objectMapper.readTree(created.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();

        mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A20\",\"capacity\":2,\"area\":\"大厅\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("桌号 A20 已存在，请换一个桌号"));

        // 编辑自身：保留原桌号（修改容量）应当成功
        mockMvc.perform(put("/api/v1/tables/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A20\",\"capacity\":8,\"area\":\"大厅\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capacity").value(8));
    }

    // ---------- 用例 3：编辑桌台可改字段，状态不受影响 ----------

    /**
     * 编辑后容量/区域/桌号/启用标记更新；响应状态仍为 IDLE（状态只能由就餐流程改变）。
     */
    @Test
    void updateTableChangesFieldsAndKeepsStatus() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A30\",\"capacity\":4,\"area\":\"大厅\",\"enabled\":true}"))
                .andExpect(status().isOk())
                .andReturn();
        Long id = objectMapper.readTree(created.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();

        mockMvc.perform(put("/api/v1/tables/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A31\",\"capacity\":6,\"area\":\"包厢\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tableNo").value("A31"))
                .andExpect(jsonPath("$.data.area").value("包厢"))
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.status").value("IDLE"));

        assertEquals("A31", diningTableRepository.findById(id).orElseThrow().getTableNo());
        assertEquals(TableStatus.IDLE, diningTableRepository.findById(id).orElseThrow().getStatus());
    }

    // ---------- 用例 4：使用中的桌台不能停用 ----------

    /**
     * 开台后（DINING + OPEN 订单）尝试停用 → 400；作废订单释放桌台后可以停用。
     * 停用保护必须同时检查状态与未结账订单：状态可能因历史数据不一致，订单是权威来源。
     */
    @Test
    void cannotDisableTableInUse() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A40\",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode createdNode = objectMapper.readTree(created.getResponse().getContentAsByteArray());
        Long tableId = createdNode.path("data").path("id").asLong();

        // 开台：餐桌变 DINING，产生 OPEN 订单
        MvcResult opened = mockMvc.perform(post("/api/v1/orders/open")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + tableId + "}"))
                .andExpect(status().isOk())
                .andReturn();
        Long orderId = objectMapper.readTree(opened.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();

        String disableBody = "{\"tableNo\":\"A40\",\"capacity\":4,\"area\":\"大厅\",\"enabled\":false}";
        mockMvc.perform(put("/api/v1/tables/" + tableId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(disableBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("餐桌 A40 正在使用中，不能停用"));

        // 作废订单（餐桌回 IDLE）后允许停用
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"测试释放\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/tables/" + tableId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(disableBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
    }

    // ---------- 用例 5：停用桌台开台与整单提交都被拒绝 ----------

    /**
     * 空闲桌台可停用（用例 4 已验证）；停用后 /orders/open 与 /orders/submit 都返回 400。
     */
    @Test
    void disabledTableBlockedForOpenAndSubmit() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A50\",\"capacity\":4,\"area\":\"大厅\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andReturn();
        Long tableId = objectMapper.readTree(created.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();

        mockMvc.perform(post("/api/v1/orders/open")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + tableId + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("餐桌 A50 已停用，不能开台"));

        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + tableId + ",\"items\":[{\"dishId\":1,\"quantity\":1}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("餐桌 A50 已停用，不能下单"));

        assertTrue(salesOrderRepository.findByTableIdAndStatus(tableId, OrderStatus.OPEN).isEmpty(),
                "停用桌台不能产生任何订单");
    }

    // ---------- 用例 6：收银员看不到停用桌台、也不能维护 ----------

    /**
     * 管理员带 includeDisabled=true 可见停用桌；不带则不可见；
     * 收银员即使带 includeDisabled=true 也看不到；收银员 POST/PUT 桌台返回 403。
     */
    @Test
    void cashierCannotSeeDisabledTablesNorWrite() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/tables")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A60\",\"capacity\":4,\"area\":\"大厅\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andReturn();
        Long tableId = objectMapper.readTree(created.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();

        // 管理员：includeDisabled=true 能看到
        assertTrue(indexOf(listData(get("/api/v1/tables").param("includeDisabled", "true")), tableId) >= 0,
                "管理员带 includeDisabled=true 应看到停用桌台");
        // 管理员：不传参数看不到
        assertTrue(indexOf(listData(get("/api/v1/tables")), tableId) < 0,
                "管理员默认列表不应包含停用桌台");

        // 收银员：即使带 includeDisabled=true 也看不到（后端强制）
        JsonNode cashierView = listData(get("/api/v1/tables").param("includeDisabled", "true")
                .with(user("table-test-cashier").roles("CASHIER")));
        assertTrue(indexOf(cashierView, tableId) < 0, "收银员无论如何都不能看到停用桌台");

        // 收银员不能新增/编辑桌台（安全规则 403 由 SecurityConfig 强制）
        mockMvc.perform(post("/api/v1/tables")
                        .with(user("table-test-cashier").roles("CASHIER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A61\",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/tables/" + tableId)
                        .with(user("table-test-cashier").roles("CASHIER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableNo\":\"A60\",\"capacity\":4,\"area\":\"大厅\"}"))
                .andExpect(status().isForbidden());
    }

    // ---------- 用例 7：旧数据（area/enabled 为空）补默认 ----------

    /**
     * 直接落库创建历史格式桌台（两个新字段为空）：列表返回 area="大厅"、enabled=true、
     * 且可正常开台（enabled 为 null 视为启用，不会被当成停用桌）。
     */
    @Test
    void legacyTableWithNullFieldsGetsDefaults() throws Exception {
        DiningTable legacy = new DiningTable();
        legacy.setTableNo("T99");
        legacy.setCapacity(4);
        legacy.setArea(null);
        legacy.setEnabled(null);
        legacy.setStatus(TableStatus.IDLE);
        DiningTable saved = diningTableRepository.save(legacy);

        JsonNode data = listData(get("/api/v1/tables"));
        int idx = indexOf(data, saved.getId());
        assertTrue(idx >= 0, "旧桌台必须在列表中");
        assertEquals("大厅", data.get(idx).path("area").asText(), "旧桌台区域为空时补默认大厅");
        assertEquals(true, data.get(idx).path("enabled").asBoolean(), "旧桌台启用值为空时按启用处理");

        // null enabled 视为启用：开台成功
        mockMvc.perform(post("/api/v1/orders/open")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + saved.getId() + "}"))
                .andExpect(status().isOk());
    }

    // ---------- 用例 8：停用与整单提交并发，最多只能成功一个 ----------

    /**
     * 审计 #1 并发竞态回归：管理员停用空闲桌（updateTable enabled=false）
     * 与收银员向该桌整单提交（orders/submit）同时执行。
     * 两个操作共用餐桌悲观锁，最终必须"要么停用成功且无 OPEN 订单，
     * 要么下单成功且桌台仍启用"，绝不出现"已停用却仍有 OPEN 订单"；
     * 且两操作最多一个成功（另一个按业务规则被拒）。
     * 该测试不使用外层事务，以便两个线程看到真实提交结果。
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentDisableAndSubmitOnlyOneWins() throws Exception {
        DiningTable table = createDirectTable();
        Dish dish = createDirectDish("并发停用测试菜", "10.00");
        String tableNo = table.getTableNo();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> disableTask = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                tableService.updateTable(table.getId(),
                        new TableRequest(tableNo, 4, "大厅", false));
                return true;
            } catch (IllegalArgumentException wouldBeInUse) {
                return false;
            }
        };
        Callable<Boolean> submitTask = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                orderService.submitOrder(new SubmitOrderRequest(table.getId(),
                        List.of(new SubmitOrderItemRequest(dish.getId(), 1, null))));
                return true;
            } catch (IllegalArgumentException wouldBeDisabled) {
                return false;
            }
        };

        try {
            Future<Boolean> disable = executor.submit(disableTask);
            Future<Boolean> submit = executor.submit(submitTask);
            assertTrue(ready.await(5, TimeUnit.SECONDS), "两个并发任务应及时准备完成");
            start.countDown();

            boolean disableSuccess = disable.get(10, TimeUnit.SECONDS);
            boolean submitSuccess = submit.get(10, TimeUnit.SECONDS);
            assertEquals(1, (disableSuccess ? 1 : 0) + (submitSuccess ? 1 : 0),
                    "两操作必须恰好一个成功：先拿到锁的业务获胜，另一个被业务规则拒绝");

            // 最终一致性：不允许"已停用且存在 OPEN 订单"
            DiningTable after = diningTableRepository.findById(table.getId()).orElseThrow();
            boolean hasOpen = salesOrderRepository
                    .findByTableIdAndStatus(table.getId(), OrderStatus.OPEN)
                    .isPresent();
            assertNotEquals(Boolean.FALSE.equals(after.getEnabled()) && hasOpen, true,
                    "竞态后不能出现：已停用却仍有 OPEN 订单");
        } finally {
            executor.shutdownNow();
            // 清理（本测试不参与外层事务）
            salesOrderRepository.findAll().stream()
                    .filter(o -> o.getTableId().equals(table.getId()))
                    .forEach(o -> salesOrderItemRepository.deleteAll(
                            salesOrderItemRepository.findByOrderIdOrderByIdAsc(o.getId())));
            salesOrderRepository.findAll().stream()
                    .filter(o -> o.getTableId().equals(table.getId()))
                    .forEach(salesOrderRepository::delete);
            diningTableRepository.findById(table.getId()).ifPresent(diningTableRepository::delete);
            dishRepository.findById(dish.getId()).ifPresent(dishRepository::delete);
            dishCategoryRepository.findById(dish.getCategory().getId()).ifPresent(dishCategoryRepository::delete);
        }
    }

    // ---------- 公共辅助方法 ----------

    /** 直接落库创建空闲桌台。 */
    private DiningTable createDirectTable() {
        DiningTable table = new DiningTable();
        table.setTableNo("CD" + (System.nanoTime() % 1_000_000_000L));
        table.setCapacity(4);
        table.setArea("大厅");
        table.setEnabled(true);
        table.setStatus(TableStatus.IDLE);
        return diningTableRepository.save(table);
    }

    /** 直接落库创建在售菜品（独立分类）。 */
    private Dish createDirectDish(String name, String price) {
        DishCategory category = new DishCategory();
        category.setName("并发测试分类-" + name);
        category.setSortNo(99);
        category.setEnabled(true);
        DishCategory savedCategory = dishCategoryRepository.save(category);
        Dish dish = new Dish();
        dish.setCategory(savedCategory);
        dish.setName(name);
        dish.setSalePrice(new BigDecimal(price));
        dish.setStatus(DishStatus.ON_SALE);
        dish.setDescription(null);
        return dishRepository.save(dish);
    }

    /** GET 请求并返回响应 data。 */
    private JsonNode listData(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data");
    }

    /** 在桌台列表按 id 查找；找不到返回 -1。 */
    private int indexOf(JsonNode data, long id) {
        for (int i = 0; i < data.size(); i++) {
            if (data.get(i).path("id").asLong() == id) {
                return i;
            }
        }
        return -1;
    }
}
