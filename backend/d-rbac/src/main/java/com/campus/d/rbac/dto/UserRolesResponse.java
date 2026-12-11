package com.campus.d.rbac.dto;

import java.util.List;

public record UserRolesResponse(Long userId, List<RoleResponse> roles) {
}
