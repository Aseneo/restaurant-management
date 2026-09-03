package com.example.restaurant_backend.security;

import com.example.restaurant_backend.common.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

/**
 * 安全过滤器的统一 JSON 输出器。
 * 认证和 CSRF 错误发生在 Controller 之前，不能依赖 RestControllerAdvice，因此集中在这里包装 ApiResponse。
 */
@Component
public class SecurityErrorWriter {

    private final ObjectMapper objectMapper;

    public SecurityErrorWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 写出与业务接口相同结构的错误响应，且不暴露异常堆栈。 */
    public void write(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(status, message));
    }
}
