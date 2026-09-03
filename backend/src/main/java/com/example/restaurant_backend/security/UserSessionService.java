package com.example.restaurant_backend.security;

import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 账号会话登记与失效服务。
 * 管理员停用账号、改变角色或重置密码时，通过用户名找到该账号的全部会话并标记过期。
 */
@Service
public class UserSessionService {

    private final SessionRegistry sessionRegistry;

    public UserSessionService(SessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    /** 自定义登录成功后手工登记会话，让后续的强制失效功能能够找到它。 */
    public void register(Authentication authentication, HttpSession session) {
        if (session != null) {
            sessionRegistry.registerNewSession(session.getId(), authentication.getPrincipal());
        }
    }

    /** 正常退出时同步移除登记信息；HttpSession 监听器仍会作为兜底清理。 */
    public void remove(String sessionId) {
        if (sessionId != null) {
            sessionRegistry.removeSessionInformation(sessionId);
        }
    }

    /**
     * 让指定用户名的全部会话在下一次请求时返回 401。
     * 只匹配 UserDetails 的用户名，不依赖数据库实体对象相等性。
     */
    public void expireAll(String username) {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof UserDetails userDetails
                    && userDetails.getUsername().equals(username)) {
                for (SessionInformation session : sessionRegistry.getAllSessions(principal, false)) {
                    session.expireNow();
                }
            }
        }
    }

    /**
     * 账号修改处于数据库事务中时，把会话失效安排到提交成功之后。
     * 这样即使保存失败并回滚，也不会误把仍然有效的用户踢下线。
     */
    public void expireAllAfterCommit(String username) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            expireAll(username);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                expireAll(username);
            }
        });
    }
}
