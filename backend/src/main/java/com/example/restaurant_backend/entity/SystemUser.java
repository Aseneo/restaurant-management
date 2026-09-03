package com.example.restaurant_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

/**
 * 系统登录账号实体，映射 system_user 表。
 * 密码字段只保存 BCrypt 哈希；Controller 永远通过 DTO 返回账号，不能直接暴露本实体。
 */
@Entity
@Table(name = "system_user",
        uniqueConstraints = @UniqueConstraint(name = "uk_system_user_username", columnNames = "username"))
public class SystemUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 登录名在创建时确定，Service 不提供修改用户名的业务入口。 */
    @Column(nullable = false, length = 50)
    private String username;

    /** BCrypt 密码哈希；该值不得写入日志或任何 API 响应。 */
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    /** 页面顶栏和账号列表显示的姓名。 */
    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;

    /** ADMIN 管理员 / CASHIER 收银员，以字符串保存，避免枚举顺序变化影响旧数据。 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    /** false 表示账号停用，既不能重新登录，已有会话也会被管理服务标记失效。 */
    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 首次入库时统一补齐创建、更新时间，避免 Controller 接受客户端时间。 */
    @PrePersist
    public void beforeInsert() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    /** 每次实体更新时由后端记录最后修改时间。 */
    @PreUpdate
    public void beforeUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public UserRole getRole() {
        return role;
    }

    public void setRole(UserRole role) {
        this.role = role;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
