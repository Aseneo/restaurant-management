package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.MenuHighlightResponse;
import com.example.restaurant_backend.service.MenuService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 菜单接口（追加开发 §6.2）：顾客点餐界面的亮点菜单（店长推荐 + 近期人气菜）。
 * 权限：ADMIN 与 CASHIER 均可访问（SecurityConfig 强制，收银员把点餐界面展示给顾客）。
 */
@RestController
@RequestMapping("/api/v1/menu")
public class MenuController {

    private final MenuService menuService;

    /**
     * 构造方法注入 MenuService。
     */
    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    /**
     * GET /api/v1/menu/highlights?limit=6
     * 亮点菜单：limit 默认 6、范围 1—12（越界 400）；
     * 返回包含菜名/分类/价格/描述/图片/推荐标记/近 30 天销量，
     * 排序为推荐优先→销量降序→菜品 ID 升序，只统计 PAID 订单销量。
     */
    @GetMapping("/highlights")
    public ApiResponse<List<MenuHighlightResponse>> highlights(
            @RequestParam(required = false) Integer limit) {
        return ApiResponse.success(menuService.highlights(limit));
    }
}
