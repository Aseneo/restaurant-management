package com.example.restaurant_backend.config;

import com.example.restaurant_backend.security.SecurityErrorWriter;
import com.example.restaurant_backend.security.SystemUserDetailsService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/**
 * 后端安全总配置：数据库密码认证、服务端会话、CSRF、角色权限以及统一 401/403 JSON。
 * 页面隐藏菜单只改善体验；真正的权限边界全部由这里的请求规则强制执行。
 */
@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** REST 登录控制器使用该 AuthenticationManager 校验数据库账号和 BCrypt 密码。 */
    @Bean
    public AuthenticationManager authenticationManager(SystemUserDetailsService userDetailsService,
                                                       PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /** 自定义 JSON 登录必须显式把 SecurityContext 保存进 HttpSession。 */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** Token 同时落 Cookie，前端通过 /auth/csrf 响应读取值后放入写请求头。 */
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        return new CookieCsrfTokenRepository();
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** 把会话创建和销毁事件同步给 SessionRegistry，避免留下过期登记。 */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   SecurityContextRepository securityContextRepository,
                                                   CsrfTokenRepository csrfTokenRepository,
                                                   SessionRegistry sessionRegistry,
                                                   SecurityErrorWriter errorWriter) throws Exception {
        CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();

        http
                // 本项目由 Vue 页面处理登录，不使用框架默认表单、Basic Auth 或重定向式退出。
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                        .requireExplicitSave(true))
                .sessionManagement(session -> {
                    session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED);
                    session.sessionFixation(fixation -> fixation.changeSessionId());
                    // -1 表示不限制并发登录数量；启用登记是为了账号停用/改密后能使旧会话失效。
                    session.maximumSessions(-1)
                            .sessionRegistry(sessionRegistry)
                            .expiredSessionStrategy(event -> errorWriter.write(
                                    event.getResponse(), 401, "登录状态已失效，请重新登录"));
                })
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        // 前端从 JSON 取得原始 Token 并通过请求头回传，使用直接值处理器最清楚。
                        .csrfTokenRequestHandler(csrfRequestHandler))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                errorWriter.write(response, 401, "请先登录"))
                        .accessDeniedHandler((request, response, exception) ->
                                errorWriter.write(response, 403, "没有权限执行此操作")))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/health", "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers("/api/v1/auth/**").authenticated()
                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/categories", "/api/v1/dishes", "/api/v1/tables")
                        .hasAnyRole("ADMIN", "CASHIER")
                        // 亮点菜单是收银员展示给顾客的点餐界面数据，ADMIN/CASHIER 均可读（追加开发 §9）
                        .requestMatchers(HttpMethod.GET, "/api/v1/menu/highlights")
                        .hasAnyRole("ADMIN", "CASHIER")
                        // 桌台维护（新增/编辑/启停）仅管理员（追加开发 §9）
                        .requestMatchers(HttpMethod.POST, "/api/v1/tables").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/tables/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/dishes").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/dishes/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/dishes/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/orders/**").hasAnyRole("ADMIN", "CASHIER")
                        .requestMatchers("/api/v1/account-entries/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/settlements/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/reports/**").hasRole("ADMIN")
                        .anyRequest().authenticated());

        return http.build();
    }
}
