package com.campus.d.rbac.dto;

public record RoleResponse(String roleCode, String roleName, String scopeType, Long scopeRefId) {
}
