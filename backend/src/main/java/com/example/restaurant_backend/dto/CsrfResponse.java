package com.example.restaurant_backend.dto;

/** 前端发送写请求所需的 CSRF Token 与请求头名称。 */
public record CsrfResponse(String token, String headerName) {
}
