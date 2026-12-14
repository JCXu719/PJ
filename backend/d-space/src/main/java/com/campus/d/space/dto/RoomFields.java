package com.campus.d.space.dto;

import com.campus.d.space.domain.RoomType;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public interface RoomFields {

    Set<String> FIELDS = Set.of("roomCode", "roomName", "campus", "building",
            "floor", "roomType", "departmentId", "capacity");

    String roomCode();
    String roomName();
    String campus();
    String building();
    Integer floor();
    RoomType roomType();
    Long departmentId();
    Integer capacity();

    // 仅约束本模块的 JSON 输入，避免 Jackson 将字符串、浮点数或枚举序号隐式转换。
    static void checkShape(JsonNode body, boolean full) {
        if (!body.isObject() || (full && body.size() != FIELDS.size())) {
            throw new IllegalArgumentException("空间请求字段不完整");
        }
        body.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            boolean valid = switch (entry.getKey()) {
                case "floor", "capacity" -> value.isNull() || value.isIntegralNumber() && value.canConvertToInt();
                case "departmentId" -> value.isNull() || value.isIntegralNumber() && value.canConvertToLong();
                case "building" -> value.isNull() || value.isTextual();
                case "roomName", "roomCode", "campus", "roomType" -> value.isTextual();
                default -> false;
            };
            if (!valid) {
                throw new IllegalArgumentException("空间请求字段不合法");
            }
        });
        if (!body.hasNonNull("roomType")) {
            throw new IllegalArgumentException("缺少空间类型");
        }
    }
}
