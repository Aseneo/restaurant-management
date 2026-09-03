package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.TableRequest;
import com.example.restaurant_backend.dto.TableResponse;
import com.example.restaurant_backend.service.TableService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 桌台接口（追加开发 §7.2）：
 * - GET  /api/v1/tables?includeDisabled=true：ADMIN/CASHIER 可查；
 *   收银员无论带不带 includeDisabled 都只能看到启用桌台（ServiceImpl 按身份过滤，后端强制）；
 *   管理员带 includeDisabled=true 可见停用桌台（维护页用）。
 * - POST /api/v1/tables：仅 ADMIN（SecurityConfig 强制）。
 * - PUT  /api/v1/tables/{id}：仅 ADMIN；带停用保护。
 * 不提供 DELETE：桌台被历史订单引用，不能物理删除。
 */
@RestController
@RequestMapping("/api/v1/tables")
public class TableController {

    private final TableService tableService;

    /**
     * 构造方法注入 TableService。
     */
    public TableController(TableService tableService) {
        this.tableService = tableService;
    }

    /**
     * GET /api/v1/tables?includeDisabled=true
     * 桌台列表：按区域、桌号升序；收银员强制只看到启用桌台，
     * 管理员传 includeDisabled=true 才包含停用桌台。
     */
    @GetMapping
    public ApiResponse<List<TableResponse>> listTables(
            @RequestParam(defaultValue = "false") boolean includeDisabled,
            Authentication authentication) {
        return ApiResponse.success(tableService.listTables(includeDisabled, isAdmin(authentication)));
    }

    /**
     * POST /api/v1/tables
     * 新增桌台（仅 ADMIN）：桌号唯一、容量 1—50、区域必填；状态固定 IDLE。
     */
    @PostMapping
    public ApiResponse<TableResponse> createTable(@Valid @RequestBody TableRequest request) {
        return ApiResponse.success(tableService.createTable(request));
    }

    /**
     * PUT /api/v1/tables/{id}
     * 编辑桌台（仅 ADMIN）：可改桌号/容量/区域/启用标记；
     * 正在使用（DINING 或有 OPEN 订单）的桌台不能停用；状态不可由此接口修改。
     */
    @PutMapping("/{id}")
    public ApiResponse<TableResponse> updateTable(@PathVariable Long id,
                                                  @Valid @RequestBody TableRequest request) {
        return ApiResponse.success(tableService.updateTable(id, request));
    }

    /**
     * 从当前认证信息判断是否管理员：不仅决定"接口层权限"（SecurityConfig 已强制），
     * 还决定桌台列表是否按身份过滤停用桌台（管理页 vs 收银页）。
     */
    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
    }
}
