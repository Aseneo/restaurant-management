package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.CheckoutRequest;
import com.example.restaurant_backend.dto.OpenOrderRequest;
import com.example.restaurant_backend.dto.OrderItemRequest;
import com.example.restaurant_backend.dto.OrderResponse;
import com.example.restaurant_backend.dto.OrderSummaryResponse;
import com.example.restaurant_backend.dto.SubmitOrderRequest;
import com.example.restaurant_backend.dto.VoidOrderRequest;
import com.example.restaurant_backend.entity.OrderStatus;
import com.example.restaurant_backend.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 订单接口：开台、订单查询、订单明细、结账与作废入口。
 * Controller 只负责收参数、调 Service、包装统一响应，不写业务规则；
 * 业务校验（餐桌状态、重复订单、停售菜品、金额重算、明细归属、结账事务）全部在 OrderService。
 */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    /**
     * 构造方法注入 OrderService，由 Spring 自动装配。
     */
    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * POST /api/v1/orders/open
     * 开台：请求体 { "tableId": 1 }，餐桌必须为空闲且无未结账订单。
     * 成功后创建 OPEN 订单并把餐桌改为 DINING，返回订单完整信息。
     * @Valid 触发 OpenOrderRequest 的 tableId 非空校验。
     */
    @PostMapping("/open")
    public ApiResponse<OrderResponse> openOrder(@Valid @RequestBody OpenOrderRequest request) {
        return ApiResponse.success(orderService.openOrder(request));
    }

    /**
     * POST /api/v1/orders/submit
     * 整单提交（追加开发文档 §5.1）：顾客选好餐桌和菜品后一次性提交，
     * 后端在同一个事务里创建 OPEN 待支付订单、写入全部明细快照并把餐桌改为 DINING。
     * 请求体只允许 { tableId, items: [ { dishId, quantity, remark } ] }，
     * 金额一律由后端按数据库菜品价格计算；@Valid 触发 items 非空与数量/备注校验。
     * 说明：与 /open 的区别——/open 只创建空开台订单，/submit 立即带上完整预结清单。
     */
    @PostMapping("/submit")
    public ApiResponse<OrderResponse> submitOrder(@Valid @RequestBody SubmitOrderRequest request) {
        return ApiResponse.success(orderService.submitOrder(request));
    }

    /**
     * GET /api/v1/orders
     * 历史订单条件查询（第4天文档 §4.2）：orderNo 模糊匹配、status/tableId 精确匹配、
     * startDate/endDate 按 openedAt 自然日筛选（包含首尾），结果按 openedAt 倒序，不分页。
     * 所有参数可省略；date 格式非法时由 Spring 转成 400。
     * 说明：无路径 GET 只匹配 /api/v1/orders 本身，与 /open、/{id} 子路径不冲突。
     */
    @GetMapping
    public ApiResponse<List<OrderSummaryResponse>> listOrders(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) Long tableId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.success(orderService.listOrders(orderNo, status, tableId, startDate, endDate));
    }

    /**
     * GET /api/v1/orders/{id}
     * 按订单 ID 查询详情；订单不存在返回 404。
     * 返回结构包含明细列表；OPEN 订单的支付和账目为 null。
     */
    @GetMapping("/{id}")
    public ApiResponse<OrderResponse> getOrder(@PathVariable Long id) {
        return ApiResponse.success(orderService.getOrder(id));
    }

    /**
     * GET /api/v1/orders/open?tableId={tableId}
     * 按餐桌查询当前未结账订单，供前端刷新后恢复正在就餐的桌台。
     * 餐桌不存在或没有 OPEN 订单都返回 404，不伪造空订单。
     */
    @GetMapping("/open")
    public ApiResponse<OrderResponse> getOpenOrder(@RequestParam Long tableId) {
        return ApiResponse.success(orderService.getOpenOrderByTable(tableId));
    }

    /**
     * POST /api/v1/orders/{orderId}/items
     * 为订单添加菜品明细：请求体 { dishId, quantity, remark }。
     * 后端从数据库读取在售菜品并保存菜名/单价快照，随后重算订单金额并返回完整订单。
     * @Valid 触发数量 1—99、备注长度校验。
     */
    @PostMapping("/{orderId}/items")
    public ApiResponse<OrderResponse> addItem(@PathVariable Long orderId,
                                              @Valid @RequestBody OrderItemRequest request) {
        return ApiResponse.success(orderService.addItem(orderId, request));
    }

    /**
     * PUT /api/v1/orders/{orderId}/items/{itemId}
     * 修改明细数量/备注：请求体 { quantity, remark }（不含 dishId，dishId 字段会被忽略）。
     * 明细必须属于地址中的订单；修改后重算金额并返回完整订单。
     */
    @PutMapping("/{orderId}/items/{itemId}")
    public ApiResponse<OrderResponse> updateItem(@PathVariable Long orderId,
                                                 @PathVariable Long itemId,
                                                 @Valid @RequestBody OrderItemRequest request) {
        return ApiResponse.success(orderService.updateItem(orderId, itemId, request));
    }

    /**
     * DELETE /api/v1/orders/{orderId}/items/{itemId}
     * 删除订单明细；明细必须属于地址中的订单。删除后重算金额并返回完整订单。
     */
    @DeleteMapping("/{orderId}/items/{itemId}")
    public ApiResponse<OrderResponse> deleteItem(@PathVariable Long orderId,
                                                 @PathVariable Long itemId) {
        return ApiResponse.success(orderService.deleteItem(orderId, itemId));
    }

    /**
     * POST /api/v1/orders/{orderId}/checkout
     * 模拟结账：请求体 { discountType, discountAmount, paymentMethod }（不提交应收/实收金额）。
     * 后端重算金额、校验优惠、生成支付记录与收入账目、订单变 PAID、餐桌恢复 IDLE，返回完整订单。
     * @Valid 触发优惠类型/金额/支付方式校验。
     */
    @PostMapping("/{orderId}/checkout")
    public ApiResponse<OrderResponse> checkout(@PathVariable Long orderId,
                                               @Valid @RequestBody CheckoutRequest request) {
        return ApiResponse.success(orderService.checkout(orderId, request));
    }

    /**
     * POST /api/v1/orders/{orderId}/void
     * 作废未结账订单：请求体 { reason }；订单变 VOIDED（记录原因与时间），餐桌恢复 IDLE。
     * 已结账订单不支持退款，因此不能作废。
     */
    @PostMapping("/{orderId}/void")
    public ApiResponse<OrderResponse> voidOrder(@PathVariable Long orderId,
                                                @Valid @RequestBody VoidOrderRequest request) {
        return ApiResponse.success(orderService.voidOrder(orderId, request));
    }
}
