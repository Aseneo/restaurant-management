package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.CreateUserRequest;
import com.example.restaurant_backend.dto.ResetUserPasswordRequest;
import com.example.restaurant_backend.dto.UpdateUserRequest;
import com.example.restaurant_backend.dto.UserResponse;
import com.example.restaurant_backend.entity.SystemUser;
import com.example.restaurant_backend.entity.UserRole;
import com.example.restaurant_backend.exception.BusinessConflictException;
import com.example.restaurant_backend.exception.ResourceNotFoundException;
import com.example.restaurant_backend.repository.SystemUserRepository;
import com.example.restaurant_backend.security.UserSessionService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * 管理员账号服务：查询、创建、编辑和重置密码。
 * 这里集中保证用户名唯一、禁止自我停用/降级以及至少保留一个启用管理员。
 */
@Service
public class UserService {

    private final SystemUserRepository systemUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserSessionService userSessionService;

    public UserService(SystemUserRepository systemUserRepository,
                       PasswordEncoder passwordEncoder,
                       UserSessionService userSessionService) {
        this.systemUserRepository = systemUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.userSessionService = userSessionService;
    }

    /** 按 id 升序返回账号安全视图，绝不包含密码哈希。 */
    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return systemUserRepository.findAllByOrderByIdAsc().stream().map(this::toResponse).toList();
    }

    /** 创建默认启用的新账号；用户名统一转小写并主动检查重复。 */
    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        String username = normalizeUsername(request.username());
        if (systemUserRepository.existsByUsername(username)) {
            throw new BusinessConflictException("用户名已存在：" + username);
        }

        SystemUser user = new SystemUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName().trim());
        user.setRole(request.role());
        user.setEnabled(true);
        return toResponse(systemUserRepository.save(user));
    }

    /**
     * 修改显示名、角色和启用状态。
     * 悲观锁让“最后管理员”判断与保存处于同一串行区段，避免并发请求同时越过检查。
     */
    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest request, String operatorUsername) {
        List<SystemUser> lockedUsers = systemUserRepository.findAllForUpdate();
        SystemUser user = lockedUsers.stream()
                .filter(candidate -> candidate.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("账号不存在：" + id));

        boolean removesAdmin = user.getRole() == UserRole.ADMIN
                && user.isEnabled()
                && (request.role() != UserRole.ADMIN || !request.enabled());
        boolean editsSelf = user.getUsername().equals(operatorUsername);
        if (editsSelf && removesAdmin) {
            throw new BusinessConflictException("不能停用自己或把自己的管理员角色降级");
        }
        if (removesAdmin) {
            long enabledAdminCount = lockedUsers.stream()
                    .filter(candidate -> candidate.isEnabled() && candidate.getRole() == UserRole.ADMIN)
                    .count();
            if (enabledAdminCount <= 1) {
                throw new BusinessConflictException("系统必须至少保留一个启用的管理员");
            }
        }

        UserRole oldRole = user.getRole();
        boolean oldEnabled = user.isEnabled();
        user.setDisplayName(request.displayName().trim());
        user.setRole(request.role());
        user.setEnabled(request.enabled());
        UserResponse response = toResponse(systemUserRepository.save(user));

        // 权限或启用状态改变后，旧会话中的权限快照不能继续使用。
        if (oldRole != request.role() || oldEnabled != request.enabled()) {
            userSessionService.expireAllAfterCommit(user.getUsername());
        }
        return response;
    }

    /** 管理员重置密码后使目标账号全部旧会话失效，防止旧凭据继续使用。 */
    @Transactional
    public void resetPassword(Long id, ResetUserPasswordRequest request) {
        SystemUser user = systemUserRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("账号不存在：" + id));
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        systemUserRepository.save(user);
        userSessionService.expireAllAfterCommit(user.getUsername());
    }

    private String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private UserResponse toResponse(SystemUser user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole(),
                user.isEnabled(), user.getCreatedAt(), user.getUpdatedAt());
    }
}
