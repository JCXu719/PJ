package com.campus.d.rbac.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.campus.d.rbac.domain.Department;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.domain.UserAccount;
import com.campus.d.rbac.dto.RoleResponse;
import com.campus.d.rbac.dto.UserProfileResponse;
import com.campus.d.rbac.mapper.DepartmentMapper;
import com.campus.d.rbac.mapper.RoleMapper;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserProfileAssemblerTest {

    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private RoleMapper roleMapper;

    private UserProfileAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new UserProfileAssembler(departmentMapper, roleMapper);
    }

    @Test
    void assemblesDepartmentRolesAndTimestamps() {
        UserAccount user = user(101L, 1L);
        user.setCreatedAt(LocalDateTime.of(2026, 12, 6, 9, 30));
        when(departmentMapper.findById(1L)).thenReturn(department());
        RoleAssignment assignment = new RoleAssignment();
        assignment.setRoleCode("STUDENT");
        assignment.setRoleName("学生");
        assignment.setScopeType("GLOBAL");
        when(roleMapper.findAssignmentsByUserId(101L)).thenReturn(List.of(assignment));

        UserProfileResponse profile = assembler.assemble(user);

        assertEquals(101L, profile.id());
        assertEquals("计算机学院", profile.department().departmentName());
        assertEquals("STUDENT", profile.roles().get(0).roleCode());
        assertEquals(
                LocalDateTime.of(2026, 12, 6, 9, 30).atZone(ZoneId.systemDefault()).toInstant(),
                profile.createdAt());
    }

    @Test
    void keepsDepartmentEmptyWhenUserHasNone() {
        UserAccount user = user(205L, null);
        when(roleMapper.findAssignmentsByUserId(205L)).thenReturn(List.of());

        UserProfileResponse profile = assembler.assemble(user);

        assertNull(profile.department());
        assertTrue(profile.roles().isEmpty());
        verifyNoInteractions(departmentMapper);
    }

    @Test
    void mapsAssignmentToRoleResponse() {
        RoleAssignment assignment = new RoleAssignment();
        assignment.setRoleCode("DEPARTMENT_APPROVER");
        assignment.setRoleName("院系审批员");
        assignment.setScopeType("DEPARTMENT");
        assignment.setScopeRefId(1L);

        RoleResponse response = assembler.toRoleResponse(assignment);

        assertEquals(new RoleResponse("DEPARTMENT_APPROVER", "院系审批员", "DEPARTMENT", 1L), response);
    }

    private UserAccount user(Long id, Long departmentId) {
        UserAccount user = new UserAccount();
        user.setId(id);
        user.setUsername("student01");
        user.setUserNo("20260001");
        user.setRealName("测试用户");
        user.setPhone("13800000001");
        user.setEmail("user@campus.edu.cn");
        user.setDepartmentId(departmentId);
        return user;
    }

    private Department department() {
        Department department = new Department();
        department.setId(1L);
        department.setDepartmentCode("CS");
        department.setDepartmentName("计算机学院");
        return department;
    }
}
