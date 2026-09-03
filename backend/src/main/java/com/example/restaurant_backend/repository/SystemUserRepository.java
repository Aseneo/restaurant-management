package com.example.restaurant_backend.repository;

import com.example.restaurant_backend.entity.SystemUser;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * 系统账号数据访问层。
 * 用户名在 Service 中统一转成小写后保存，本 Repository 只负责查询和必要的并发锁定。
 */
public interface SystemUserRepository extends JpaRepository<SystemUser, Long> {

    Optional<SystemUser> findByUsername(String username);

    boolean existsByUsername(String username);

    List<SystemUser> findAllByOrderByIdAsc();

    /**
     * 编辑角色或启用状态时锁住账号集合，防止两个管理员并发操作时同时移除最后一个启用管理员。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM SystemUser u ORDER BY u.id ASC")
    List<SystemUser> findAllForUpdate();
}
