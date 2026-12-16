package com.campus.d.space.dto;

import com.campus.common.exception.ApiException;
import com.campus.d.space.domain.ResourceStatus;
import com.fasterxml.jackson.databind.JsonNode;

public record UpdateResourceStatusRequest(ResourceStatus status, String reason) {

    public UpdateResourceStatusRequest {
        if (status == null) {
            throw ApiException.validation("status", "请选择有效的基础状态");
        }
        if (status != ResourceStatus.NORMAL && (reason == null
                || reason.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)))) {
            throw ApiException.validation("reason", "停用或注销时原因不能为空白");
        }
        if (reason != null && reason.codePointCount(0, reason.length()) > 255) {
            throw ApiException.validation("reason", "原因不能超过 255 个字符");
        }
    }

    public static UpdateResourceStatusRequest parse(JsonNode body) {
        body.fieldNames().forEachRemaining(field -> {
            if (!field.equals("status") && !field.equals("reason")) {
                throw ApiException.validation(field, "不允许提交该字段");
            }
        });
        ResourceStatus status;
        try {
            status = ResourceStatus.valueOf(body.path("status").asText(""));
        } catch (IllegalArgumentException ex) {
            throw ApiException.validation("status", "请选择有效的基础状态");
        }
        if (body.hasNonNull("reason") && !body.get("reason").isTextual()) {
            throw ApiException.validation("reason", "原因必须为字符串");
        }
        return new UpdateResourceStatusRequest(status, body.path("reason").textValue());
    }

    public String storedReason() {
        return status == ResourceStatus.NORMAL ? null : reason;
    }
}
