package com.campus.d.rbac.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import com.campus.d.rbac.dto.UserRolesResponse;
import com.campus.d.rbac.mapper.DepartmentMapper;
import com.campus.d.rbac.mapper.RoleMapper;
import com.campus.d.rbac.mapper.UserMapper;
import com.campus.d.rbac.security.CurrentUser;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private UserProfileAssembler profileAssembler;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userMapper, roleMapper, departmentMapper, passwordEncoder, profileAssembler);
    }

    @Test
    void listRequiresSuperAdmin() {
        ApiException ex = assertThrows(
                ApiException.class,
                () -> userService.list(viewer(101L, "STUDENT"), 1, 20, null, null, null));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verifyNoInteractions(userMapper);
    }

    @Test
    void listReturnsPageWithDepartmentAndRoles() {
        UserAccount first = user(101L, "student01", 1L);
        UserAccount second = user(102L, "teacher01", null);
        when(userMapper.search(null, null, null, 0, 20)).thenReturn(List.of(first, second));
        when(userMapper.count(null, null, null)).thenReturn(2L);
        when(departmentMapper.findAll()).thenReturn(List.of(department(1L, "计算机学院")));
        RoleAssignment studentRole = assignment(101L, "STUDENT", "学生", "GLOBAL", null);
        RoleAssignment teacherRole = assignment(102L, "TEACHER", "教师", "GLOBAL", null);
        when(roleMapper.findAssignmentsByUserIds(List.of(101L, 102L)))
                .thenReturn(List.of(studentRole, teacherRole));

        PageResponse<UserListItem> page =
                userService.list(viewer(1L, "SUPER_ADMIN"), 1, 20, null, null, null);

        assertEquals(1, page.page());
        assertEquals(20, page.size());
        assertEquals(2, page.total());
        assertEquals("计算机学院", page.items().get(0).departmentName());
        assertEquals("STUDENT", page.items().get(0).roles().get(0).roleCode());
        assertEquals("GLOBAL", page.items().get(0).roles().get(0).scopeType());
        assertEquals(null, page.items().get(1).departmentName());
    }

    @Test
    void getAllowsSelfButForbidsOtherUser() {
        UserAccount user = user(101L, "student01", 1L);
        when(userMapper.findById(101L)).thenReturn(user);
        UserProfileResponse profile = profile(101L);
        when(profileAssembler.assemble(user)).thenReturn(profile);

        assertEquals(profile, userService.get(viewer(101L, "STUDENT"), 101L));

        ApiException ex = assertThrows(
                ApiException.class, () -> userService.get(viewer(101L, "STUDENT"), 102L));
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
    }

    @Test
    void getReturnsNotFoundForMissingUser() {
        when(userMapper.findById(999L)).thenReturn(null);

        ApiException ex = assertThrows(
                ApiException.class, () -> userService.get(viewer(1L, "SUPER_ADMIN"), 999L));

        assertEquals("USER_NOT_FOUND", ex.getCode());
    }

    @Test
    void updateKeepsDepartmentWhenNotProvided() {
        UserAccount existing = user(101L, "student01", 1L);
        UserAccount updated = user(101L, "student01", 1L);
        updated.setRealName("李四");
        when(userMapper.findById(101L)).thenReturn(existing, updated);
        when(profileAssembler.assemble(updated)).thenReturn(profile(101L));

        userService.update(
                viewer(101L, "STUDENT"),
                101L,
                new UpdateUserRequest("李四", "13900000002", "lisi@campus.edu.cn", null));

        verify(userMapper).updateProfile(101L, "李四", "13900000002", "lisi@campus.edu.cn", 1L);
    }

    @Test
    void updateRejectsUnknownDepartment() {
        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        when(departmentMapper.findById(99L)).thenReturn(null);

        ApiException ex = assertThrows(
                ApiException.class,
                () -> userService.update(
                        viewer(1L, "SUPER_ADMIN"),
                        101L,
                        new UpdateUserRequest("李四", "13900000002", "lisi@campus.edu.cn", 99L)));

        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals("departmentId", ex.getFieldErrors().get(0).field());
    }

    @Test
    void deleteForbidsSelfAndDeletesOtherUser() {
        ApiException ex = assertThrows(
                ApiException.class, () -> userService.delete(viewer(1L, "SUPER_ADMIN"), 1L));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("SELF_DELETE_FORBIDDEN", ex.getCode());

        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        userService.delete(viewer(1L, "SUPER_ADMIN"), 101L);
        verify(userMapper).deleteById(101L);
    }

    @Test
    void deleteRequiresSuperAdmin() {
        ApiException ex = assertThrows(
                ApiException.class, () -> userService.delete(viewer(101L, "STUDENT"), 102L));

        assertEquals("AUTH_FORBIDDEN", ex.getCode());
        verifyNoInteractions(userMapper);
    }

    @Test
    void changePasswordChecksOldPasswordForSelf() {
        UserAccount user = user(101L, "student01", 1L);
        user.setPasswordHash("old-hash");
        when(userMapper.findById(101L)).thenReturn(user);
        when(passwordEncoder.matches("wrong", "old-hash")).thenReturn(false);

        ApiException ex = assertThrows(
                ApiException.class,
                () -> userService.changePassword(
                        viewer(101L, "STUDENT"), 101L, new ChangePasswordRequest("wrong", "Student@456")));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("USER_OLD_PASSWORD_MISMATCH", ex.getCode());
        verify(userMapper, never()).updatePassword(any(), anyString());
    }

    @Test
    void changePasswordUpdatesHashForSelf() {
        UserAccount user = user(101L, "student01", 1L);
        user.setPasswordHash("old-hash");
        when(userMapper.findById(101L)).thenReturn(user);
        when(passwordEncoder.matches("Student@123", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("Student@456")).thenReturn("new-hash");

        userService.changePassword(
                viewer(101L, "STUDENT"), 101L, new ChangePasswordRequest("Student@123", "Student@456"));

        verify(userMapper).updatePassword(101L, "new-hash");
    }

    @Test
    void changePasswordAdminResetSkipsOldPassword() {
        UserAccount user = user(101L, "student01", 1L);
        when(userMapper.findById(101L)).thenReturn(user);
        when(passwordEncoder.encode("Reset@1234")).thenReturn("reset-hash");

        userService.changePassword(
                viewer(1L, "SUPER_ADMIN"), 101L, new ChangePasswordRequest(null, "Reset@1234"));

        verify(userMapper).updatePassword(101L, "reset-hash");
        verify(passwordEncoder, never()).matches(any(), anyString());
    }

    @Test
    void changePasswordForbidsOtherUserForNonAdmin() {
        ApiException ex = assertThrows(
                ApiException.class,
                () -> userService.changePassword(
                        viewer(101L, "STUDENT"), 102L, new ChangePasswordRequest(null, "Student@456")));

        assertEquals("AUTH_FORBIDDEN", ex.getCode());
    }

    @Test
    void getRolesReturnsAssignmentsForSelf() {
        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        RoleAssignment assignment = assignment(101L, "STUDENT", "学生", "GLOBAL", null);
        RoleResponse roleResponse = new RoleResponse("STUDENT", "学生", "GLOBAL", null);
        when(roleMapper.findAssignmentsByUserId(101L)).thenReturn(List.of(assignment));
        when(profileAssembler.toRoleResponse(assignment)).thenReturn(roleResponse);

        UserRolesResponse response = userService.getRoles(viewer(101L, "STUDENT"), 101L);

        assertEquals(101L, response.userId());
        assertEquals(List.of(roleResponse), response.roles());
    }

    @Test
    void assignRolesRejectsDuplicateAssignment() {
        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        when(roleMapper.findByCode("TEACHER")).thenReturn(role(2L, "TEACHER"));
        AssignRolesRequest request = new AssignRolesRequest(List.of(
                new RoleAssignmentRequest("TEACHER", "GLOBAL", null),
                new RoleAssignmentRequest("TEACHER", "GLOBAL", null)));

        ApiException ex = assertThrows(
                ApiException.class, () -> userService.assignRoles(viewer(1L, "SUPER_ADMIN"), 101L, request));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("DUPLICATE_ROLE_IN_REQUEST", ex.getCode());
    }

    @Test
    void assignRolesValidatesScopeRef() {
        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        AssignRolesRequest globalWithRef = new AssignRolesRequest(
                List.of(new RoleAssignmentRequest("TEACHER", "GLOBAL", 1L)));
        ApiException globalEx = assertThrows(
                ApiException.class,
                () -> userService.assignRoles(viewer(1L, "SUPER_ADMIN"), 101L, globalWithRef));
        assertEquals("VALIDATION_ERROR", globalEx.getCode());

        AssignRolesRequest departmentWithoutRef = new AssignRolesRequest(
                List.of(new RoleAssignmentRequest("TEACHER", "DEPARTMENT", null)));
        ApiException departmentEx = assertThrows(
                ApiException.class,
                () -> userService.assignRoles(viewer(1L, "SUPER_ADMIN"), 101L, departmentWithoutRef));
        assertEquals("VALIDATION_ERROR", departmentEx.getCode());
    }

    @Test
    void assignRolesForbidsRemovingOwnSuperAdmin() {
        when(userMapper.findById(1L)).thenReturn(user(1L, "admin01", 7L));
        when(roleMapper.findByCode("STUDENT")).thenReturn(role(1L, "STUDENT"));
        when(roleMapper.findAssignmentsByUserId(1L))
                .thenReturn(List.of(assignment(1L, "SUPER_ADMIN", "超级管理员", "GLOBAL", null)));
        AssignRolesRequest request = new AssignRolesRequest(
                List.of(new RoleAssignmentRequest("STUDENT", "GLOBAL", null)));

        ApiException ex = assertThrows(
                ApiException.class, () -> userService.assignRoles(viewer(1L, "SUPER_ADMIN"), 1L, request));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("SELF_SUPER_ADMIN_REQUIRED", ex.getCode());
    }

    @Test
    void assignRolesReplacesAssignments() {
        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        Role teacher = role(2L, "TEACHER");
        Role approver = role(3L, "DEPARTMENT_APPROVER");
        when(roleMapper.findByCode("TEACHER")).thenReturn(teacher);
        when(roleMapper.findByCode("DEPARTMENT_APPROVER")).thenReturn(approver);
        RoleAssignment teacherAssignment = assignment(101L, "TEACHER", "教师", "GLOBAL", null);
        RoleAssignment approverAssignment = assignment(101L, "DEPARTMENT_APPROVER", "院系审批员", "DEPARTMENT", 1L);
        when(roleMapper.findAssignmentsByUserId(101L))
                .thenReturn(List.of(teacherAssignment, approverAssignment));
        when(profileAssembler.toRoleResponse(teacherAssignment))
                .thenReturn(new RoleResponse("TEACHER", "教师", "GLOBAL", null));
        when(profileAssembler.toRoleResponse(approverAssignment))
                .thenReturn(new RoleResponse("DEPARTMENT_APPROVER", "院系审批员", "DEPARTMENT", 1L));
        AssignRolesRequest request = new AssignRolesRequest(List.of(
                new RoleAssignmentRequest("TEACHER", "GLOBAL", null),
                new RoleAssignmentRequest("DEPARTMENT_APPROVER", "DEPARTMENT", 1L)));

        UserRolesResponse response =
                userService.assignRoles(viewer(1L, "SUPER_ADMIN"), 101L, request);

        verify(roleMapper).deleteAssignmentsByUserId(101L);
        verify(roleMapper).insertAssignment(101L, 2L, "GLOBAL", null);
        verify(roleMapper).insertAssignment(101L, 3L, "DEPARTMENT", 1L);
        assertEquals(2, response.roles().size());
    }

    @Test
    void assignRolesRejectsUnknownRole() {
        when(userMapper.findById(101L)).thenReturn(user(101L, "student01", 1L));
        when(roleMapper.findByCode("UNKNOWN")).thenReturn(null);
        AssignRolesRequest request = new AssignRolesRequest(
                List.of(new RoleAssignmentRequest("UNKNOWN", "GLOBAL", null)));

        ApiException ex = assertThrows(
                ApiException.class, () -> userService.assignRoles(viewer(1L, "SUPER_ADMIN"), 101L, request));

        assertEquals("VALIDATION_ERROR", ex.getCode());
    }

    private CurrentUser viewer(Long id, String... roleCodes) {
        List<RoleAssignment> assignments = Arrays.stream(roleCodes)
                .map(code -> assignment(id, code, code, "GLOBAL", null))
                .toList();
        return new CurrentUser(id, "user" + id, assignments);
    }

    private UserAccount user(Long id, String username, Long departmentId) {
        UserAccount user = new UserAccount();
        user.setId(id);
        user.setUsername(username);
        user.setUserNo("2026000" + id);
        user.setRealName("测试用户");
        user.setPhone("13800000001");
        user.setEmail("user@campus.edu.cn");
        user.setDepartmentId(departmentId);
        return user;
    }

    private Department department(Long id, String name) {
        Department department = new Department();
        department.setId(id);
        department.setDepartmentCode("CS");
        department.setDepartmentName(name);
        return department;
    }

    private Role role(Long id, String code) {
        Role role = new Role();
        role.setId(id);
        role.setRoleCode(code);
        role.setRoleName(code);
        return role;
    }

    private RoleAssignment assignment(
            Long userId, String code, String name, String scopeType, Long scopeRefId) {
        RoleAssignment assignment = new RoleAssignment();
        assignment.setUserId(userId);
        assignment.setRoleCode(code);
        assignment.setRoleName(name);
        assignment.setScopeType(scopeType);
        assignment.setScopeRefId(scopeRefId);
        return assignment;
    }

    private UserProfileResponse profile(Long id) {
        return new UserProfileResponse(
                id, "student01", "20260001", "测试用户", "13800000001", "user@campus.edu.cn", null, List.of(), null, null);
    }
}
