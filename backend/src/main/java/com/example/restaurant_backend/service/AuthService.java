package com.example.restaurant_backend.service;

import com.example.restaurant_backend.dto.ChangePasswordRequest;
import com.example.restaurant_backend.dto.CurrentUserResponse;
import com.example.restaurant_backend.entity.SystemUser;
import com.example.restaurant_backend.exception.UnauthorizedException;
import com.example.restaurant_backend.repository.SystemUserRepository;
import com.example.restaurant_backend.security.UserSessionService;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 当前登录用户资料与本人改密业务；不负责管理员维护其他账号。 */
@Service
public class AuthService {

    private final SystemUserRepository systemUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserSessionService userSessionService;

    public AuthService(SystemUserRepository systemUserRepository,
                       PasswordEncoder passwordEncoder,
                       UserSessionService userSessionService) {
        this.systemUserRepository = systemUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.userSessionService = userSessionService;
    }

    /** 查询会话对应的最新数据库资料，避免页面长期展示已经删除或停用的身份。 */
    @Transactional(readOnly = true)
    public CurrentUserResponse currentUser(Authentication authentication) {
        return toCurrentResponse(getActiveUser(authentication));
    }

    /**
     * 使用正确原密码修改本人密码。事务提交后使该账号所有旧会话失效，Controller 再销毁当前会话。
     */
    @Transactional
    public void changePassword(Authentication authentication, ChangePasswordRequest request) {
        SystemUser user = getActiveUser(authentication);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("原密码错误");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        systemUserRepository.save(user);
        // 提交成功后，即便同账号在其他浏览器登录，也必须重新验证新密码。
        userSessionService.expireAllAfterCommit(user.getUsername());
    }

    private SystemUser getActiveUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new UnauthorizedException("请先登录");
        }
        SystemUser user = systemUserRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new UnauthorizedException("登录账号已不存在，请重新登录"));
        if (!user.isEnabled()) {
            userSessionService.expireAll(user.getUsername());
            throw new UnauthorizedException("账号已停用，请联系管理员");
        }
        return user;
    }

    private CurrentUserResponse toCurrentResponse(SystemUser user) {
        return new CurrentUserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }
}
