package com.campus.d.rbac.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record AssignRolesRequest(
        @NotNull(message = "角色列表不能为空")
        @Size(min = 1, message = "至少保留一个角色")
        List<@Valid RoleAssignmentRequest> roles) {
}
