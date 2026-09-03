package com.example.restaurant_backend.dto;

import com.example.restaurant_backend.entity.TableStatus;

/**
 * 桌台响应 DTO（追加开发 §7.2）。
 * 说明：实体上的 area/enabled 对旧数据可能为空（加列前已有的桌台），
 * 组装时统一补默认——area 为空补"大厅"、enabled 为空补 true（视为启用），
 * 保证前端永远拿到完整字段而不是 null，也不必为旧数据写迁移脚本。
 */
public record TableResponse(
        Long id,
        String tableNo,
        Integer capacity,
        String area,
        boolean enabled,
        TableStatus status
) {
}
