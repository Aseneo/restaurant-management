package com.example.restaurant_backend.security;

import com.example.restaurant_backend.entity.SystemUser;
import com.example.restaurant_backend.repository.SystemUserRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Spring Security 的数据库账号加载器。
 * 它把 SystemUser 转成框架认识的 UserDetails，并把角色转换为 ROLE_ADMIN/ROLE_CASHIER。
 */
@Service
public class SystemUserDetailsService implements UserDetailsService {

    private final SystemUserRepository systemUserRepository;

    public SystemUserDetailsService(SystemUserRepository systemUserRepository) {
        this.systemUserRepository = systemUserRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String normalizedUsername = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        SystemUser user = systemUserRepository.findByUsername(normalizedUsername)
                .orElseThrow(() -> new UsernameNotFoundException("用户名或密码错误"));

        return User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .roles(user.getRole().name())
                .disabled(!user.isEnabled())
                .build();
    }
}
