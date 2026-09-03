package com.example.restaurant_backend;

import com.example.restaurant_backend.entity.SystemUser;
import com.example.restaurant_backend.entity.UserRole;
import com.example.restaurant_backend.repository.SystemUserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 最终收尾安全接口集成测试。
 * 与旧业务测试不同，本类不注入模拟管理员：它真实取得 CSRF Token、登录、保留 HttpSession，
 * 用来证明匿名 401、缺 Token 403、两角色权限以及账号停用/改密后的会话失效都由生产配置执行。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityApiTest {

    private static final String ADMIN_A = "ztest_admin_a";
    private static final String ADMIN_B = "ztest_admin_b";
    private static final String CASHIER = "ztest_cashier";
    private static final String PASSWORD = "Testpass123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private SystemUserRepository systemUserRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private SessionRegistry sessionRegistry;

    private SystemUser adminA;
    private SystemUser adminB;
    private SystemUser cashier;

    /** 每个用例使用固定前缀的独立账号，不依赖也不覆盖用户开发库里的真实账号。 */
    @BeforeEach
    void createTestAccounts() {
        removeTestSessions();
        systemUserRepository.findAll().stream()
                .filter(user -> user.getUsername().startsWith("ztest_"))
                .forEach(systemUserRepository::delete);
        systemUserRepository.flush();

        adminA = saveUser(ADMIN_A, "测试管理员甲", UserRole.ADMIN, true, PASSWORD);
        adminB = saveUser(ADMIN_B, "测试管理员乙", UserRole.ADMIN, true, PASSWORD);
        cashier = saveUser(CASHIER, "测试收银员", UserRole.CASHIER, true, PASSWORD);
    }

    @AfterEach
    void cleanTestAccounts() {
        removeTestSessions();
        systemUserRepository.findAll().stream()
                .filter(user -> user.getUsername().startsWith("ztest_"))
                .forEach(systemUserRepository::delete);
        systemUserRepository.flush();
    }

    /** 默认管理员必须存在，数据库字段是 BCrypt 哈希而不是需求文档中的初始明文。 */
    @Test
    void defaultAdminPasswordIsBcryptHash() {
        SystemUser admin = systemUserRepository.findByUsername("admin").orElseThrow();
        assertNotEquals("demo123456", admin.getPasswordHash());
        assertTrue(admin.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches("demo123456", admin.getPasswordHash()));
    }

    /** 未登录访问业务接口返回统一 401；任何写请求缺少 CSRF 都先被统一 403 拒绝。 */
    @Test
    void anonymousAndMissingCsrfAreRejectedAsJson() throws Exception {
        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.data").value((Object) null));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", ADMIN_A, "password", PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    /** 正确密码建立会话；错误密码和停用账号均不能登录。 */
    @Test
    void loginValidatesPasswordAndEnabledState() throws Exception {
        TestClient client = login(ADMIN_A, PASSWORD);
        mockMvc.perform(withClient(get("/api/v1/auth/me"), client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(ADMIN_A))
                .andExpect(jsonPath("$.data.role").value("ADMIN"));

        performLogin(ADMIN_A, "Wrongpass123")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));

        cashier.setEnabled(false);
        systemUserRepository.saveAndFlush(cashier);
        performLogin(CASHIER, PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号已停用，请联系管理员"));
    }

    /** ADMIN 可查账号；CASHIER 可查基础数据和订单，但管理员功能必须由后端返回 403。 */
    @Test
    void roleMatrixIsEnforcedByBackend() throws Exception {
        TestClient adminClient = login(ADMIN_A, PASSWORD);
        TestClient cashierClient = login(CASHIER, PASSWORD);

        mockMvc.perform(withClient(get("/api/v1/users"), adminClient))
                .andExpect(status().isOk());
        mockMvc.perform(withClient(get("/api/v1/dishes"), cashierClient))
                .andExpect(status().isOk());
        mockMvc.perform(withClient(get("/api/v1/orders"), cashierClient))
                .andExpect(status().isOk());
        mockMvc.perform(withClient(get("/api/v1/users"), cashierClient))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(withClient(get("/api/v1/reports/daily-revenue")
                        .param("startDate", "2026-09-03")
                        .param("endDate", "2026-09-03"), cashierClient))
                .andExpect(status().isForbidden());
        mockMvc.perform(withClient(post("/api/v1/dishes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"), cashierClient))
                .andExpect(status().isForbidden());
    }

    /** 管理员可创建、编辑和重置账号；响应不能泄露密码哈希，用户名大小写归一后仍唯一。 */
    @Test
    void administratorCanManageAccountsWithoutLeakingHash() throws Exception {
        TestClient adminClient = login(ADMIN_A, PASSWORD);
        String createdUsername = "ztest_new_user";

        MvcResult created = mockMvc.perform(withClient(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "username", createdUsername.toUpperCase(),
                                "displayName", "新收银员",
                                "role", "CASHIER",
                                "password", "Startpass123"))), adminClient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(createdUsername))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();
        long userId = responseData(created).path("id").asLong();

        mockMvc.perform(withClient(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "username", createdUsername,
                                "displayName", "重复账号",
                                "role", "CASHIER",
                                "password", "Startpass123"))), adminClient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        mockMvc.perform(withClient(put("/api/v1/users/" + userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "displayName", "晚班收银员",
                                "role", "CASHIER",
                                "enabled", true))), adminClient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("晚班收银员"));

        mockMvc.perform(withClient(put("/api/v1/users/" + userId + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("newPassword", "Resetpass123"))), adminClient))
                .andExpect(status().isOk());
        performLogin(createdUsername, "Startpass123").andExpect(status().isUnauthorized());
        login(createdUsername, "Resetpass123");
    }

    /** 当前管理员不能通过账号编辑接口停用自己或把自己降级。 */
    @Test
    void administratorCannotDisableOrDemoteSelf() throws Exception {
        TestClient client = login(ADMIN_A, PASSWORD);

        mockMvc.perform(withClient(put("/api/v1/users/" + adminA.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "displayName", "测试管理员甲",
                                "role", "ADMIN",
                                "enabled", false))), client))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        mockMvc.perform(withClient(put("/api/v1/users/" + adminA.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "displayName", "测试管理员甲",
                                "role", "CASHIER",
                                "enabled", true))), client))
                .andExpect(status().isConflict());
    }

    /** 即使操作者不是目标账号，也不能停用数据库中最后一个启用管理员。 */
    @Test
    @Transactional
    void systemKeepsAtLeastOneEnabledAdministrator() throws Exception {
        TestClient operator = login(ADMIN_B, PASSWORD);

        // 登录完成后在测试事务内暂时停用除 adminA 外的管理员；用例结束会整体回滚。
        systemUserRepository.findAll().stream()
                .filter(user -> user.getRole() == UserRole.ADMIN && !user.getId().equals(adminA.getId()))
                .forEach(user -> user.setEnabled(false));
        systemUserRepository.flush();

        mockMvc.perform(withClient(put("/api/v1/users/" + adminA.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "displayName", "测试管理员甲",
                                "role", "CASHIER",
                                "enabled", true))), operator))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("系统必须至少保留一个启用的管理员"));
    }

    /** 管理员停用账号后，该账号已建立的会话在下一次请求时立即得到 401。 */
    @Test
    void disablingAccountExpiresExistingSession() throws Exception {
        TestClient cashierClient = login(CASHIER, PASSWORD);
        TestClient adminClient = login(ADMIN_A, PASSWORD);

        mockMvc.perform(withClient(put("/api/v1/users/" + cashier.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "displayName", "测试收银员",
                                "role", "CASHIER",
                                "enabled", false))), adminClient))
                .andExpect(status().isOk());

        mockMvc.perform(withSession(get("/api/v1/dishes"), cashierClient.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    /** 管理员重置密码后旧会话失效，且只有新密码能重新登录。 */
    @Test
    void resettingPasswordExpiresExistingSession() throws Exception {
        TestClient cashierClient = login(CASHIER, PASSWORD);
        TestClient adminClient = login(ADMIN_A, PASSWORD);

        mockMvc.perform(withClient(put("/api/v1/users/" + cashier.getId() + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("newPassword", "Cashiernew123"))), adminClient))
                .andExpect(status().isOk());

        mockMvc.perform(withSession(get("/api/v1/orders"), cashierClient.session()))
                .andExpect(status().isUnauthorized());
        performLogin(CASHIER, PASSWORD).andExpect(status().isUnauthorized());
        login(CASHIER, "Cashiernew123");
    }

    /** 本人改密要求正确原密码；成功后当前会话退出，旧密码不能再登录。 */
    @Test
    void changingOwnPasswordRequiresOldPasswordAndLogsOut() throws Exception {
        TestClient client = login(CASHIER, PASSWORD);

        mockMvc.perform(withClient(put("/api/v1/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "currentPassword", "Wrongpass123",
                                "newPassword", "Mynewpass123"))), client))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("原密码错误"));

        mockMvc.perform(withClient(put("/api/v1/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "currentPassword", PASSWORD,
                                "newPassword", "Mynewpass123"))), client))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
        performLogin(CASHIER, PASSWORD).andExpect(status().isUnauthorized());
        login(CASHIER, "Mynewpass123");
    }

    /** 注销接口销毁会话，之后不携带有效会话访问业务接口只能得到 401。 */
    @Test
    void logoutEndsAuthenticatedSession() throws Exception {
        TestClient client = login(ADMIN_A, PASSWORD);
        mockMvc.perform(withClient(post("/api/v1/auth/logout"), client))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isUnauthorized());
    }

    private SystemUser saveUser(String username, String displayName, UserRole role,
                                boolean enabled, String password) {
        SystemUser user = new SystemUser();
        user.setUsername(username);
        user.setDisplayName(displayName);
        user.setRole(role);
        user.setEnabled(enabled);
        user.setPasswordHash(passwordEncoder.encode(password));
        return systemUserRepository.saveAndFlush(user);
    }

    /** 模拟真实浏览器登录，并在登录后重新取得与新会话配套的 CSRF Token。 */
    private TestClient login(String username, String password) throws Exception {
        MvcResult loginResult = performLogin(username, password)
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertNotNull(session);
        CsrfMaterial csrf = fetchCsrf(session);
        return new TestClient(session, csrf);
    }

    private org.springframework.test.web.servlet.ResultActions performLogin(String username, String password)
            throws Exception {
        CsrfMaterial csrf = fetchCsrf(null);
        return mockMvc.perform(post("/api/v1/auth/login")
                .cookie(csrf.cookie())
                .header(csrf.headerName(), csrf.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("username", username, "password", password))));
    }

    /** GET csrf 会同时返回 JSON Token 和用于服务端校验的 Cookie，测试需像浏览器一样保留二者。 */
    private CsrfMaterial fetchCsrf(MockHttpSession session) throws Exception {
        MockHttpServletRequestBuilder builder = get("/api/v1/auth/csrf");
        if (session != null) {
            builder.session(session);
        }
        MvcResult result = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = responseData(result);
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie);
        return new CsrfMaterial(data.path("token").asText(), data.path("headerName").asText(), cookie);
    }

    private MockHttpServletRequestBuilder withClient(MockHttpServletRequestBuilder builder, TestClient client) {
        return builder.session(client.session())
                .cookie(client.csrf().cookie())
                .header(client.csrf().headerName(), client.csrf().token());
    }

    private MockHttpServletRequestBuilder withSession(MockHttpServletRequestBuilder builder, MockHttpSession session) {
        return builder.session(session);
    }

    private JsonNode responseData(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).path("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    /** 清理测试账号对应的 SessionRegistry 条目，避免固定用户名跨用例相互影响。 */
    private void removeTestSessions() {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof UserDetails userDetails
                    && userDetails.getUsername().startsWith("ztest_")) {
                for (SessionInformation session : sessionRegistry.getAllSessions(principal, true)) {
                    sessionRegistry.removeSessionInformation(session.getSessionId());
                }
            }
        }
    }

    private record CsrfMaterial(String token, String headerName, Cookie cookie) {
    }

    private record TestClient(MockHttpSession session, CsrfMaterial csrf) {
    }
}
