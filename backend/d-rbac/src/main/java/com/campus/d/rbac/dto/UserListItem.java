package com.campus.d.rbac.dto;

import java.time.Instant;
import java.util.List;

public record UserListItem(
        Long id,
        String username,
        String userNo,
        String realName,
        String phone,
        String email,
        Long departmentId,
        String departmentName,
        List<UserRoleSummary> roles,
        Instant createdAt) {
}
