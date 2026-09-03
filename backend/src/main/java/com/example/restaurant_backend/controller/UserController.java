package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.CreateUserRequest;
import com.example.restaurant_backend.dto.ResetUserPasswordRequest;
import com.example.restaurant_backend.dto.UpdateUserRequest;
import com.example.restaurant_backend.dto.UserResponse;
import com.example.restaurant_backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 管理员账号维护接口；访问权限由 SecurityConfig 强制限制为 ADMIN。 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** GET /api/v1/users：查询账号列表，不返回密码哈希。 */
    @GetMapping
    public ApiResponse<List<UserResponse>> listUsers() {
        return ApiResponse.success(userService.listUsers());
    }

    /** POST /api/v1/users：创建默认启用的管理员或收银员账号。 */
    @PostMapping
    public ApiResponse<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.success(userService.createUser(request));
    }

    /** PUT /api/v1/users/{id}：编辑显示名、角色和启用状态，用户名保持只读。 */
    @PutMapping("/{id}")
    public ApiResponse<UserResponse> updateUser(@PathVariable Long id,
                                                @Valid @RequestBody UpdateUserRequest request,
                                                Authentication authentication) {
        return ApiResponse.success(userService.updateUser(id, request, authentication.getName()));
    }

    /** PUT /api/v1/users/{id}/password：管理员重置密码并使目标账号旧会话失效。 */
    @PutMapping("/{id}/password")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @Valid @RequestBody ResetUserPasswordRequest request) {
        userService.resetPassword(id, request);
        return ApiResponse.success(null);
    }
}
