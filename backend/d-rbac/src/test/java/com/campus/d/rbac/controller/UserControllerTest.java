package com.campus.d.rbac.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.common.exception.GlobalExceptionHandler;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.dto.RoleResponse;
import com.campus.d.rbac.dto.UserListItem;
import com.campus.d.rbac.dto.UserRolesResponse;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.UserService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    @Mock
    private UserService userService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        authenticate();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listRejectsInvalidPaging() throws Exception {
        mockMvc.perform(get("/api/v1/users").param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/v1/users").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(userService);
    }

    @Test
    void listReturnsPage() throws Exception {
        UserListItem item = new UserListItem(
                101L, "student01", "20260001", "林知夏", "13800000001", "student01@campus.edu.cn",
                1L, "计算机学院", List.of(), null);
        when(userService.list(any(CurrentUser.class), eq(1), eq(20), any(), any(), any()))
                .thenReturn(new PageResponse<>(List.of(item), 1, 20, 1));

        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].departmentName").value("计算机学院"));
    }

    @Test
    void listReturnsForbiddenForNonAdmin() throws Exception {
        when(userService.list(any(CurrentUser.class), eq(1), eq(20), any(), any(), any()))
                .thenThrow(ApiException.forbidden());

        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));
    }

    @Test
    void deleteReturnsConflictForSelfDelete() throws Exception {
        doThrow(ApiException.conflict("SELF_DELETE_FORBIDDEN", "不允许删除当前登录的超级管理员账号"))
                .when(userService).delete(any(CurrentUser.class), eq(1L));

        mockMvc.perform(delete("/api/v1/users/1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_DELETE_FORBIDDEN"));
    }

    @Test
    void assignRolesReturnsUpdatedRoles() throws Exception {
        when(userService.assignRoles(any(CurrentUser.class), eq(101L), any()))
                .thenReturn(new UserRolesResponse(
                        101L, List.of(new RoleResponse("TEACHER", "教师", "GLOBAL", null))));

        mockMvc.perform(put("/api/v1/users/101/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[{\"roleCode\":\"TEACHER\",\"scopeType\":\"GLOBAL\",\"scopeRefId\":null}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(101))
                .andExpect(jsonPath("$.roles[0].roleCode").value("TEACHER"));
    }

    @Test
    void assignRolesRejectsEmptyList() throws Exception {
        mockMvc.perform(put("/api/v1/users/101/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(userService);
    }

    @Test
    void getRolesReturnsAssignments() throws Exception {
        when(userService.getRoles(any(CurrentUser.class), eq(101L)))
                .thenReturn(new UserRolesResponse(
                        101L, List.of(new RoleResponse("STUDENT", "学生", "GLOBAL", null))));

        mockMvc.perform(get("/api/v1/users/101/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0].roleCode").value("STUDENT"));
    }

    private void authenticate() {
        RoleAssignment role = new RoleAssignment();
        role.setRoleCode("SUPER_ADMIN");
        CurrentUser principal = new CurrentUser(1L, "admin01", List.of(role));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.authorities()));
    }
}
