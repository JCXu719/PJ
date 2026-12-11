package com.campus.d.rbac.service;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.Department;
import com.campus.d.rbac.domain.Role;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.domain.UserAccount;
import com.campus.d.rbac.dto.AssignRolesRequest;
import com.campus.d.rbac.dto.ChangePasswordRequest;
import com.campus.d.rbac.dto.RoleAssignmentRequest;
import com.campus.d.rbac.dto.RoleResponse;
import com.campus.d.rbac.dto.UpdateUserRequest;
import com.campus.d.rbac.dto.UserListItem;
import com.campus.d.rbac.dto.UserProfileResponse;
import com.campus.d.rbac.dto.UserRoleSummary;
import com.campus.d.rbac.dto.UserRolesResponse;
import com.campus.d.rbac.mapper.DepartmentMapper;
import com.campus.d.rbac.mapper.RoleMapper;
import com.campus.d.rbac.mapper.UserMapper;
import com.campus.d.rbac.security.CurrentUser;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final String SUPER_ADMIN = "SUPER_ADMIN";
    private static final String GLOBAL_SCOPE = "GLOBAL";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final DepartmentMapper departmentMapper;
    private final PasswordEncoder passwordEncoder;
    private final UserProfileAssembler profileAssembler;

    public UserService(
            UserMapper userMapper,
            RoleMapper roleMapper,
            DepartmentMapper departmentMapper,
            PasswordEncoder passwordEncoder,
            UserProfileAssembler profileAssembler) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.departmentMapper = departmentMapper;
        this.passwordEncoder = passwordEncoder;
        this.profileAssembler = profileAssembler;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserListItem> list(
            CurrentUser viewer, int page, int size, String keyword, String roleCode, Long departmentId) {
        requireSuperAdmin(viewer);
        String normalizedKeyword = normalize(keyword);
        String normalizedRole = normalize(roleCode);
        int offset = (page - 1) * size;

        List<UserAccount> users =
                userMapper.search(normalizedKeyword, normalizedRole, departmentId, offset, size);
        long total = userMapper.count(normalizedKeyword, normalizedRole, departmentId);

        Map<Long, String> departmentNames = departmentMapper.findAll().stream()
                .collect(Collectors.toMap(Department::getId, Department::getDepartmentName));
        Map<Long, List<RoleAssignment>> assignments = users.isEmpty()
                ? Map.of()
                : roleMapper.findAssignmentsByUserIds(users.stream().map(UserAccount::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(RoleAssignment::getUserId));

        List<UserListItem> items = users.stream()
                .map(user -> new UserListItem(
                        user.getId(),
                        user.getUsername(),
                        user.getUserNo(),
                        user.getRealName(),
                        user.getPhone(),
                        user.getEmail(),
                        user.getDepartmentId(),
                        departmentNames.get(user.getDepartmentId()),
                        assignments.getOrDefault(user.getId(), List.of()).stream()
                                .map(role -> new UserRoleSummary(role.getRoleCode(), role.getScopeType()))
                                .toList(),
                        toInstant(user.getCreatedAt())))
                .toList();
        return new PageResponse<>(items, page, size, total);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse get(CurrentUser viewer, Long userId) {
        requireSelfOrAdmin(viewer, userId);
        return profileAssembler.assemble(findUser(userId));
    }

    @Transactional
    public UserProfileResponse update(CurrentUser viewer, Long userId, UpdateUserRequest request) {
        requireSelfOrAdmin(viewer, userId);
        UserAccount user = findUser(userId);
        Long departmentId = request.departmentId() == null ? user.getDepartmentId() : request.departmentId();
        if (request.departmentId() != null && departmentMapper.findById(request.departmentId()) == null) {
            throw ApiException.validation("departmentId", "所属院系不存在");
        }
        userMapper.updateProfile(
                userId, request.realName().trim(), request.phone().trim(), request.email().trim(), departmentId);
        return profileAssembler.assemble(findUser(userId));
    }

    @Transactional
    public void delete(CurrentUser viewer, Long userId) {
        requireSuperAdmin(viewer);
        if (viewer.id().equals(userId)) {
            throw ApiException.conflict("SELF_DELETE_FORBIDDEN", "不允许删除当前登录的超级管理员账号");
        }
        findUser(userId);
        userMapper.deleteById(userId);
    }

    @Transactional
    public void changePassword(CurrentUser viewer, Long userId, ChangePasswordRequest request) {
        boolean self = viewer.id().equals(userId);
        if (!self) {
            requireSuperAdmin(viewer);
        }
        UserAccount user = findUser(userId);
        if (self
                && (request.oldPassword() == null
                        || !passwordEncoder.matches(request.oldPassword(), user.getPasswordHash()))) {
            throw ApiException.badRequest("USER_OLD_PASSWORD_MISMATCH", "旧密码不正确");
        }
        userMapper.updatePassword(userId, passwordEncoder.encode(request.newPassword()));
    }

    @Transactional(readOnly = true)
    public UserRolesResponse getRoles(CurrentUser viewer, Long userId) {
        requireSelfOrAdmin(viewer, userId);
        findUser(userId);
        return new UserRolesResponse(userId, toRoleResponses(roleMapper.findAssignmentsByUserId(userId)));
    }

    @Transactional
    public UserRolesResponse assignRoles(CurrentUser viewer, Long userId, AssignRolesRequest request) {
        requireSuperAdmin(viewer);
        findUser(userId);

        List<RoleAssignmentRequest> requested = request.roles();
        if (requested == null || requested.isEmpty()) {
            throw ApiException.validation("roles", "至少保留一个角色");
        }
        List<ResolvedRole> resolved = validateAndResolve(requested);

        if (viewer.id().equals(userId)
                && hasSuperAdmin(roleMapper.findAssignmentsByUserId(userId))
                && requested.stream().noneMatch(role -> SUPER_ADMIN.equals(role.roleCode()))) {
            throw ApiException.conflict("SELF_SUPER_ADMIN_REQUIRED", "不能撤销当前登录账号的超级管理员角色");
        }

        roleMapper.deleteAssignmentsByUserId(userId);
        for (ResolvedRole role : resolved) {
            roleMapper.insertAssignment(userId, role.role().getId(), role.scopeType(), role.scopeRefId());
        }
        return new UserRolesResponse(userId, toRoleResponses(roleMapper.findAssignmentsByUserId(userId)));
    }

    private List<ResolvedRole> validateAndResolve(List<RoleAssignmentRequest> requested) {
        Set<String> seen = new HashSet<>();
        List<ResolvedRole> resolved = new ArrayList<>();
        for (RoleAssignmentRequest item : requested) {
            String scopeType = item.scopeType();
            if (GLOBAL_SCOPE.equals(scopeType) && item.scopeRefId() != null) {
                throw ApiException.validation("roles", "GLOBAL 授权范围不能填写 scopeRefId");
            }
            if (!GLOBAL_SCOPE.equals(scopeType) && item.scopeRefId() == null) {
                throw ApiException.validation("roles", "DEPARTMENT/ROOM 授权范围必须填写 scopeRefId");
            }
            String key = item.roleCode() + "|" + scopeType + "|" + (item.scopeRefId() == null ? "" : item.scopeRefId());
            if (!seen.add(key)) {
                throw ApiException.badRequest("DUPLICATE_ROLE_IN_REQUEST", "同一角色及授权范围不能重复分配");
            }
            Role role = roleMapper.findByCode(item.roleCode());
            if (role == null) {
                throw ApiException.validation("roles", "角色不存在：" + item.roleCode());
            }
            resolved.add(new ResolvedRole(role, scopeType, item.scopeRefId()));
        }
        return resolved;
    }

    private List<RoleResponse> toRoleResponses(List<RoleAssignment> assignments) {
        return assignments.stream().map(profileAssembler::toRoleResponse).toList();
    }

    private UserAccount findUser(Long userId) {
        UserAccount user = userMapper.findById(userId);
        if (user == null) {
            throw ApiException.notFound("USER_NOT_FOUND", "用户不存在");
        }
        return user;
    }

    private void requireSuperAdmin(CurrentUser viewer) {
        if (!viewer.hasRole(SUPER_ADMIN)) {
            throw ApiException.forbidden();
        }
    }

    private void requireSelfOrAdmin(CurrentUser viewer, Long userId) {
        if (!viewer.id().equals(userId) && !viewer.hasRole(SUPER_ADMIN)) {
            throw ApiException.forbidden();
        }
    }

    private boolean hasSuperAdmin(List<RoleAssignment> assignments) {
        return assignments.stream().anyMatch(role -> SUPER_ADMIN.equals(role.getRoleCode()));
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Instant toInstant(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant();
    }

    private record ResolvedRole(Role role, String scopeType, Long scopeRefId) {
    }
}
