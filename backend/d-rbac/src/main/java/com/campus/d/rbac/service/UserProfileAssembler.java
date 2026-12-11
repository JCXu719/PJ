package com.campus.d.rbac.service;

import com.campus.d.rbac.domain.Department;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.domain.UserAccount;
import com.campus.d.rbac.dto.DepartmentResponse;
import com.campus.d.rbac.dto.RoleResponse;
import com.campus.d.rbac.dto.UserProfileResponse;
import com.campus.d.rbac.mapper.DepartmentMapper;
import com.campus.d.rbac.mapper.RoleMapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class UserProfileAssembler {

    private final DepartmentMapper departmentMapper;
    private final RoleMapper roleMapper;

    public UserProfileAssembler(DepartmentMapper departmentMapper, RoleMapper roleMapper) {
        this.departmentMapper = departmentMapper;
        this.roleMapper = roleMapper;
    }

    public UserProfileResponse assemble(UserAccount user) {
        Department department = user.getDepartmentId() == null
                ? null
                : departmentMapper.findById(user.getDepartmentId());
        List<RoleResponse> roles = roleMapper.findAssignmentsByUserId(user.getId()).stream()
                .map(this::toRoleResponse)
                .toList();
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getUserNo(),
                user.getRealName(),
                user.getPhone(),
                user.getEmail(),
                department == null
                        ? null
                        : new DepartmentResponse(
                                department.getId(), department.getDepartmentCode(), department.getDepartmentName()),
                roles,
                toInstant(user.getCreatedAt()),
                toInstant(user.getUpdatedAt()));
    }

    public RoleResponse toRoleResponse(RoleAssignment assignment) {
        return new RoleResponse(
                assignment.getRoleCode(),
                assignment.getRoleName(),
                assignment.getScopeType(),
                assignment.getScopeRefId());
    }

    private Instant toInstant(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant();
    }
}
