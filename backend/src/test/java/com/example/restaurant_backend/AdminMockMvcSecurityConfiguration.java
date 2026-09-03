package com.example.restaurant_backend;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * 既有业务接口测试的安全默认值。
 * 测试仍经过生产 SecurityFilterChain，只是为每个请求模拟已登录管理员并附合法 CSRF，
 * 从而让原有 37 项用例继续专注验证订单、日结和报表规则，而不是关闭安全过滤器。
 */
@TestConfiguration(proxyBeanMethods = false)
public class AdminMockMvcSecurityConfiguration {

    @Bean
    public MockMvcBuilderCustomizer adminSecurityDefaults() {
        return builder -> builder.defaultRequest(get("/")
                .with(user("business-test-admin").roles("ADMIN"))
                .with(csrf()));
    }
}
