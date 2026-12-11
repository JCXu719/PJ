package com.campus.d.rbac.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RoleAssignmentRequest(
        @NotBlank(message = "角色编码不能为空")
        String roleCode,

        @NotBlank(message = "授权范围类型不能为空")
        @Pattern(regexp = "^(GLOBAL|DEPARTMENT|ROOM)$", message = "授权范围类型不合法")
        String scopeType,

        Long scopeRefId) {
}
