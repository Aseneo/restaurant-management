package com.example.restaurant_backend.controller;

import com.example.restaurant_backend.common.ApiResponse;
import com.example.restaurant_backend.dto.ChangePasswordRequest;
import com.example.restaurant_backend.dto.CsrfResponse;
import com.example.restaurant_backend.dto.CurrentUserResponse;
import com.example.restaurant_backend.dto.LoginRequest;
import com.example.restaurant_backend.security.UserSessionService;
import com.example.restaurant_backend.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * 认证接口：取得 CSRF Token、登录、恢复当前用户、修改本人密码和退出。
 * 登录成功后认证信息显式保存到服务端 HttpSession，浏览器不保存密码。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final UserSessionService userSessionService;
    private final AuthService authService;

    public AuthController(AuthenticationManager authenticationManager,
                          SecurityContextRepository securityContextRepository,
                          CsrfTokenRepository csrfTokenRepository,
                          UserSessionService userSessionService,
                          AuthService authService) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
        this.userSessionService = userSessionService;
        this.authService = authService;
    }

    /** GET /api/v1/auth/csrf：匿名取得写请求所需 Token。读取 getToken() 会触发延迟 Token 创建。 */
    @GetMapping("/csrf")
    public ApiResponse<CsrfResponse> csrf(CsrfToken csrfToken) {
        return ApiResponse.success(new CsrfResponse(csrfToken.getToken(), csrfToken.getHeaderName()));
    }

    /**
     * POST /api/v1/auth/login：校验用户名、密码和启用状态，成功后创建全新的服务端会话。
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<CurrentUserResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(
                            request.username().trim().toLowerCase(Locale.ROOT), request.password()));
        } catch (DisabledException exception) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(401, "账号已停用，请联系管理员"));
        } catch (AuthenticationException exception) {
            // 不区分“不存在”与“密码错误”，避免向匿名访问者泄露账号是否存在。
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(401, "用户名或密码错误"));
        }

        // 成功认证后抛弃可能存在的旧会话，再保存新上下文，达到会话固定攻击防护目的。
        HttpSession oldSession = httpRequest.getSession(false);
        if (oldSession != null) {
            userSessionService.remove(oldSession.getId());
            oldSession.invalidate();
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);
        userSessionService.register(authentication, httpRequest.getSession(false));

        // 登录后清除匿名阶段 Token；前端随后重新 GET /auth/csrf，取得与登录会话配套的新值。
        csrfTokenRepository.saveToken(null, httpRequest, httpResponse);
        return ResponseEntity.ok(ApiResponse.success(authService.currentUser(authentication)));
    }

    /** GET /api/v1/auth/me：页面刷新时恢复真实用户身份。 */
    @GetMapping("/me")
    public ApiResponse<CurrentUserResponse> me(Authentication authentication) {
        return ApiResponse.success(authService.currentUser(authentication));
    }

    /** PUT /api/v1/auth/password：验证原密码后改密，并注销当前会话。 */
    @PutMapping("/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                            Authentication authentication,
                                            HttpServletRequest httpRequest,
                                            HttpServletResponse httpResponse) {
        authService.changePassword(authentication, request);
        clearSession(httpRequest, httpResponse);
        return ApiResponse.success(null);
    }

    /** POST /api/v1/auth/logout：销毁服务端会话并清除当前安全上下文。 */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        clearSession(httpRequest, httpResponse);
        return ApiResponse.success(null);
    }

    /** 正常退出与改密成功共用的会话清理步骤。 */
    private void clearSession(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            userSessionService.remove(session.getId());
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        csrfTokenRepository.saveToken(null, request, response);
    }
}
