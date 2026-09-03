package com.example.restaurant_backend;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.example.restaurant_backend.dto.SubmitOrderItemRequest;
import com.example.restaurant_backend.dto.SubmitOrderRequest;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.Dish;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.entity.SalesOrder;
import com.example.restaurant_backend.entity.SalesOrderItem;
import com.example.restaurant_backend.entity.TableStatus;
import com.example.restaurant_backend.repository.DiningTableRepository;
import com.example.restaurant_backend.repository.DishCategoryRepository;
import com.example.restaurant_backend.repository.DishRepository;
import com.example.restaurant_backend.repository.SalesOrderItemRepository;
import com.example.restaurant_backend.repository.SalesOrderRepository;
import com.example.restaurant_backend.service.OrderService;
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

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 追加开发第一优先级：整单提交接口（POST /api/v1/orders/submit）集成测试。
 * 覆盖文档 §5.2 的固定规则与 §11 测试要求：
 * 提交成功（OPEN+快照+DINING）、同菜合并、空购物车/停售/不存在/非法数量拒绝且回滚、
 * 同桌重复提交与并发提交最多一次、提交后可继续加菜/作废/结账、CASHIER 可提交。
 * 说明：与其他业务测试一致，通过 @Import 让每次 MockMvc 请求默认带上"已登录 ADMIN + 合法 CSRF"，
 * 测试聚焦业务规则；认证/权限本身由 SecurityApiTest 覆盖。测试为 @Transactional 回滚，自建数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminMockMvcSecurityConfiguration.class)
@Transactional
class SubmitOrderApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrderService orderService;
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

    // ---------- 用例 1：整单提交成功：OPEN 订单 + 快照明细 + 餐桌 DINING ----------

    /**
     * 一次提交两道菜（2 份 10.00 + 1 份 5.00）：订单 OPEN、原价 25.00、
     * 明细保存菜名/单价快照与备注、餐桌变 DINING、支付与账目为 null。
     */
    @Test
    void submitCreatesOpenOrderWithSnapshotsAndDiningTable() throws Exception {
        DiningTable table = createTable("S001");
        Dish dishA = createDish("整单提交测试菜A", "10.00", DishStatus.ON_SALE);
        Dish dishB = createDish("整单提交测试菜B", "5.00", DishStatus.ON_SALE);

        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + dishA.getId() + ",\"quantity\":2,\"remark\":\"少辣\"},"
                                + "{\"dishId\":" + dishB.getId() + ",\"quantity\":1,\"remark\":\"\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.tableId").value(table.getId().intValue()))
                .andExpect(jsonPath("$.data.tableNo").value("S001"))
                .andExpect(jsonPath("$.data.originalAmount").value(25.0))
                .andExpect(jsonPath("$.data.discountAmount").value(0.0))
                .andExpect(jsonPath("$.data.receivableAmount").value(25.0))
                .andExpect(jsonPath("$.data.paidAmount").value(0.0))
                .andExpect(jsonPath("$.data.payment").value(nullValue()))
                .andExpect(jsonPath("$.data.accountEntry").value(nullValue()))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].dishName").value("整单提交测试菜A"))
                .andExpect(jsonPath("$.data.items[0].unitPrice").value(10.0))
                .andExpect(jsonPath("$.data.items[0].quantity").value(2))
                .andExpect(jsonPath("$.data.items[0].subtotalAmount").value(20.0))
                .andExpect(jsonPath("$.data.items[0].remark").value("少辣"))
                .andExpect(jsonPath("$.data.items[1].dishName").value("整单提交测试菜B"))
                .andExpect(jsonPath("$.data.items[1].subtotalAmount").value(5.0));

        assertEquals(TableStatus.DINING,
                diningTableRepository.findById(table.getId()).orElseThrow().getStatus(),
                "提交成功后餐桌必须为 DINING");
        assertEquals(OrderStatus.OPEN,
                salesOrderRepository.findByTableIdAndStatus(table.getId(), OrderStatus.OPEN).orElseThrow().getStatus(),
                "数据库必须存在一张 OPEN 订单");
    }

    // ---------- 用例 2：同菜合并（合并后数量仍是 99 上限内） ----------

    /**
     * 同一道菜分两条提交（2 份 + 3 份）：订单里只生成一行明细，数量 5、小计 50.00。
     */
    @Test
    void submitSameDishMergesQuantity() throws Exception {
        DiningTable table = createTable("S002");
        Dish dish = createDish("整单合并测试菜", "10.00", DishStatus.ON_SALE);

        MvcResult result = mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + dish.getId() + ",\"quantity\":2},"
                                + "{\"dishId\":" + dish.getId() + ",\"quantity\":3}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].quantity").value(5))
                .andExpect(jsonPath("$.data.originalAmount").value(50.0))
                .andReturn();

        Long orderId = objectMapper.readTree(result.getResponse().getContentAsByteArray())
                .path("data").path("id").asLong();
        List<SalesOrderItem> items = salesOrderItemRepository.findByOrderIdOrderByIdAsc(orderId);
        assertEquals(1, items.size(), "同菜合并后必须只有一行明细");
        assertEquals(5, items.get(0).getQuantity());
    }

    // ---------- 用例 3：非法提交全部被拒且整体回滚 ----------

    /**
     * 空购物车、停售菜品、不存在的菜品、非法数量（0/100）、合并超 99 都返回 400/404；
     * 每次失败后都不能留下订单，餐桌必须保持 IDLE（事务完整回滚）。
     */
    @Test
    void invalidSubmitsRejectedAndRolledBack() throws Exception {
        DiningTable table = createTable("S003");
        Dish onSale = createDish("整单正常菜", "10.00", DishStatus.ON_SALE);
        Dish offSale = createDish("整单停售菜", "10.00", DishStatus.OFF_SALE);

        // 空购物车
        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("订单明细不能为空"));

        // 停售菜品
        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + offSale.getId() + ",\"quantity\":1}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("菜品「整单停售菜」已停售，不能加入新订单"));

        // 不存在的菜品
        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":[{\"dishId\":999999,\"quantity\":1}]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("菜品不存在：999999"));

        // 非法数量：0
        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + onSale.getId() + ",\"quantity\":0}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("数量最少为 1"));

        // 非法数量：100
        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + onSale.getId() + ",\"quantity\":100}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("数量最多为 99"));

        // 同菜合并后超过 99
        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + onSale.getId() + ",\"quantity\":60},"
                                + "{\"dishId\":" + onSale.getId() + ",\"quantity\":50}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("菜品「整单正常菜」数量合计最多 99，请分开处理"));

        // 全部被拒后：无 OPEN 订单、餐桌必须仍为 IDLE（事务回滚无残留）
        assertTrue(salesOrderRepository.findByTableIdAndStatus(table.getId(), OrderStatus.OPEN).isEmpty(),
                "非法提交不能留下任何订单");
        assertEquals(TableStatus.IDLE,
                diningTableRepository.findById(table.getId()).orElseThrow().getStatus(),
                "非法提交后餐桌必须保持 IDLE");
    }

    // ---------- 用例 4：同桌重复提交被拒绝 ----------

    /**
     * 第一笔提交成功后再提交同一桌：400，且数据库中该桌只有一张 OPEN 订单。
     */
    @Test
    void submitSameTableTwiceRejected() throws Exception {
        DiningTable table = createTable("S004");
        Dish dish = createDish("整单重复测试菜", "10.00", DishStatus.ON_SALE);
        String body = "{\"tableId\":" + table.getId() + ",\"items\":[{\"dishId\":" + dish.getId() + ",\"quantity\":1}]}";

        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该餐桌已有未结账订单，请先结账或作废"));

        long count = salesOrderRepository.findAll().stream()
                .filter(o -> o.getTableId().equals(table.getId()))
                .count();
        assertEquals(1, count, "同一张餐桌只能有一张订单");
    }

    // ---------- 用例 5：并发提交同一桌最多成功一次 ----------

    /**
     * 两个线程同时整单提交同一张桌。悲观锁使请求排队，最终只有一个成功、
     * 数据库只有一张 OPEN 订单。该测试不使用外层事务，以便两个线程看到真实提交结果。
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentSubmitSameTableCreatesOnlyOneOrder() throws Exception {
        DiningTable table = createTable("S005-" + System.nanoTime());
        Dish dish = createDish("整单并发测试菜", "10.00", DishStatus.ON_SALE);
        SubmitOrderRequest request = new SubmitOrderRequest(table.getId(),
                List.of(new SubmitOrderItemRequest(dish.getId(), 1, null)));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Boolean> task = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                orderService.submitOrder(request);
                return true;
            } catch (IllegalArgumentException expected) {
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
            assertEquals(1, successCount, "同一餐桌并发整单提交只能有一个成功");

            long openCount = salesOrderRepository.findAll().stream()
                    .filter(o -> o.getTableId().equals(table.getId()))
                    .filter(o -> o.getStatus() == OrderStatus.OPEN)
                    .count();
            assertEquals(1, openCount, "数据库中同一张餐桌只能有一张 OPEN 订单");
        } finally {
            executor.shutdownNow();
            // 手动清理（本测试不参与外层事务）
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

    // ---------- 用例 6：提交后的订单可以继续加菜、结账 ----------

    /**
     * 整单提交后继续走第三天流程：加菜 → 结账成功（PAID、支付/账目存在、餐桌 IDLE）。
     */
    @Test
    void submittedOrderCanContinueAndCheckout() throws Exception {
        DiningTable table = createTable("S006");
        Dish dishA = createDish("整单续单菜A", "10.00", DishStatus.ON_SALE);
        Dish dishB = createDish("整单续单菜B", "5.00", DishStatus.ON_SALE);
        Long orderId = submitOk(table.getId(), dishA.getId(), 2); // 20.00

        // 继续加菜
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dishId\":" + dishB.getId() + ",\"quantity\":2,\"remark\":\"加菜\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.originalAmount").value(30.0));

        // 正常结账
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"NONE\",\"discountAmount\":\"0.00\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.paidAmount").value(30.0));

        assertEquals(TableStatus.IDLE,
                diningTableRepository.findById(table.getId()).orElseThrow().getStatus(),
                "结账后餐桌必须恢复 IDLE");
    }

    // ---------- 用例 7：提交后的订单可以作废 ----------

    /**
     * 整单提交后直接作废：订单 VOIDED、餐桌 IDLE。
     */
    @Test
    void submittedOrderCanBeVoided() throws Exception {
        DiningTable table = createTable("S007");
        Dish dish = createDish("整单作废菜", "10.00", DishStatus.ON_SALE);
        Long orderId = submitOk(table.getId(), dish.getId(), 1);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/void")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"顾客放弃就餐\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VOIDED"));

        assertEquals(TableStatus.IDLE,
                diningTableRepository.findById(table.getId()).orElseThrow().getStatus());
    }

    // ---------- 用例 8：CASHIER 角色也可以整单提交 ----------

    /**
     * 用 CASHIER 身份显式覆盖默认的 ADMIN 测试身份：整单提交必须成功，
     * 验证 "/api/v1/orders/** 允许 ADMIN/CASHIER" 的安全规则覆盖了 /submit（文档 §9）。
     * （匿名 401 / 角色 403 的完整权限矩阵由 SecurityApiTest 覆盖，这里不重复。）
     */
    @Test
    void cashierCanSubmitOrder() throws Exception {
        DiningTable table = createTable("S008");
        Dish dish = createDish("整单收银员菜", "10.00", DishStatus.ON_SALE);

        mockMvc.perform(post("/api/v1/orders/submit")
                        .with(user("business-test-cashier").roles("CASHIER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + table.getId() + ",\"items\":["
                                + "{\"dishId\":" + dish.getId() + ",\"quantity\":1}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPEN"));
    }

    // ---------- 用例 9：提交后可通过查询接口恢复订单 ----------

    /**
     * 前端刷新页面后可用 GET /api/v1/orders/{id} 恢复已提交的 OPEN 订单（含明细快照）。
     */
    @Test
    void submittedOrderCanBeQueriedBack() throws Exception {
        DiningTable table = createTable("S009");
        Dish dish = createDish("整单恢复菜", "12.00", DishStatus.ON_SALE);
        Long orderId = submitOk(table.getId(), dish.getId(), 3);

        mockMvc.perform(get("/api/v1/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.items[0].dishName").value("整单恢复菜"))
                .andExpect(jsonPath("$.data.items[0].quantity").value(3))
                .andExpect(jsonPath("$.data.items[0].subtotalAmount").value(36.0));
    }

    // ---------- 公共辅助方法 ----------

    /** 整单提交（单道菜）并返回订单 ID。 */
    private Long submitOk(Long tableId, Long dishId, int quantity) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/orders/submit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":" + tableId + ",\"items\":["
                                + "{\"dishId\":" + dishId + ",\"quantity\":" + quantity + "}]}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return root.path("data").path("id").asLong();
    }

    /** 创建一张 IDLE 餐桌。 */
    private DiningTable createTable(String tableNo) {
        DiningTable table = new DiningTable();
        table.setTableNo(tableNo);
        table.setCapacity(4);
        table.setStatus(TableStatus.IDLE);
        return diningTableRepository.save(table);
    }

    /** 创建一道指定状态/价格的菜品（挂靠独立分类）。 */
    private Dish createDish(String name, String price, DishStatus status) {
        DishCategory category = new DishCategory();
        category.setName("整单测试分类-" + name);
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
}
