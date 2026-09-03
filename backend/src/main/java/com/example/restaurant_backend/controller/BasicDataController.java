package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.DishRequest;
import com.example.restaurant_backend.dto.DishResponse;
import com.example.restaurant_backend.entity.DiningTable;
import com.example.restaurant_backend.entity.DishCategory;
import com.example.restaurant_backend.entity.DishStatus;
import com.example.restaurant_backend.service.BasicDataService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 基础数据接口：菜品分类、菜品、餐桌等基础数据的查询与维护入口。
 * Controller 只负责接收请求、调用 Service 并包装统一响应，不写业务逻辑；
 * 参数校验由 DishesRequest 的 Bean Validation 注解 + @Valid 触发。
 */
@RestController
@RequestMapping("/api/v1")
public class BasicDataController {

    private final BasicDataService basicDataService;

    /**
     * 构造方法注入 Service，由 Spring 自动装配。
     */
    public BasicDataController(BasicDataService basicDataService) {
        this.basicDataService = basicDataService;
    }

    /**
     * GET /api/v1/categories
     * 查询启用的菜品分类，按 sortNo 升序返回。
     */
    @GetMapping("/categories")
    public ApiResponse<List<DishCategory>> listCategories() {
        return ApiResponse.success(basicDataService.listCategories());
    }

    /**
     * GET /api/v1/dishes?keyword=&categoryId=&status=
     * 菜品列表查询，三个筛选参数均可选：不传即不按该条件过滤，全部不传返回全部；
     * status 只能传 ON_SALE 或 OFF_SALE，非法值由 Spring 返回 400。
     */
    @GetMapping("/dishes")
    public ApiResponse<List<DishResponse>> listDishes(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) DishStatus status) {
        return ApiResponse.success(basicDataService.listDishes(keyword, categoryId, status));
    }

    /**
     * POST /api/v1/dishes
     * 新增菜品。@Valid 不能漏：它触发 DishRequest 上的校验注解
     * （菜名非空且不超过 100 字、售价大于 0、状态合法等），否则 @NotBlank/@DecimalMin 不会生效。
     */
    @PostMapping("/dishes")
    public ApiResponse<DishResponse> createDish(@Valid @RequestBody DishRequest request) {
        return ApiResponse.success(basicDataService.createDish(request));
    }

    /**
     * PUT /api/v1/dishes/{id}
     * 编辑指定菜品；@Valid 作用同上。菜品或分类不存在时由 Service 抛出资源不存在异常。
     */
    @PutMapping("/dishes/{id}")
    public ApiResponse<DishResponse> updateDish(@PathVariable Long id,
                                                @Valid @RequestBody DishRequest request) {
        return ApiResponse.success(basicDataService.updateDish(id, request));
    }

    /**
     * DELETE /api/v1/dishes/{id}
     * 删除菜品：菜品不存在返回 404；删除后该菜品不再出现在菜品查询与收银菜单中。
     * 历史订单明细保存的是下单时的菜名/单价快照，删除菜品不会影响已有订单。
     * 成功响应的 data 为 null，但保持统一响应结构（code/message/data）。
     */
    @DeleteMapping("/dishes/{id}")
    public ApiResponse<Void> deleteDish(@PathVariable Long id) {
        basicDataService.deleteDish(id);
        return ApiResponse.success(null);
    }

    /**
     * GET /api/v1/tables
     * 查询全部餐桌，按桌号升序返回。
     */
    @GetMapping("/tables")
    public ApiResponse<List<DiningTable>> listTables() {
        return ApiResponse.success(basicDataService.listTables());
    }
}
