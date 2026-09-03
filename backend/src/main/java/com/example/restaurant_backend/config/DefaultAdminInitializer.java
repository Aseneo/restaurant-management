package com.example.restaurant_backend.config;

import com.example.restaurant_backend.entity.SystemUser;
import com.example.restaurant_backend.entity.UserRole;
import com.example.restaurant_backend.repository.SystemUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 默认管理员初始化器。
 * 仅当账号表完全为空时创建 admin，密码先经 BCrypt 哈希后入库；重复启动不会重复写入。
 */
@Component
public class DefaultAdminInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DefaultAdminInitializer.class);
    private static final String DEFAULT_USERNAME = "admin";
    private static final String DEFAULT_PASSWORD = "demo123456";

    private final SystemUserRepository systemUserRepository;
    private final PasswordEncoder passwordEncoder;

    public DefaultAdminInitializer(SystemUserRepository systemUserRepository,
                                   PasswordEncoder passwordEncoder) {
        this.systemUserRepository = systemUserRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (systemUserRepository.count() > 0) {
            return;
        }

        SystemUser admin = new SystemUser();
        admin.setUsername(DEFAULT_USERNAME);
        // 明文只在应用内短暂用于 BCrypt 编码，数据库和日志中都不会出现它。
        admin.setPasswordHash(passwordEncoder.encode(DEFAULT_PASSWORD));
        admin.setDisplayName("系统管理员");
        admin.setRole(UserRole.ADMIN);
        admin.setEnabled(true);
        systemUserRepository.save(admin);
        log.info("账号表为空，已创建默认管理员账号：admin");
    }
}
