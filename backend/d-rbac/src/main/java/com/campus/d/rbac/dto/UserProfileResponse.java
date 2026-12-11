package com.campus.d.rbac.dto;

import java.time.Instant;
import java.util.List;

public record UserProfileResponse(
        Long id,
        String username,
        String userNo,
        String realName,
        String phone,
        String email,
        DepartmentResponse department,
        List<RoleResponse> roles,
        Instant createdAt,
        Instant updatedAt) {
}
