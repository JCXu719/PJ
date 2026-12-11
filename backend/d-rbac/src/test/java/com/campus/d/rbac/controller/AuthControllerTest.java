package com.campus.d.rbac.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campus.common.exception.ApiException;
import com.campus.common.exception.GlobalExceptionHandler;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.dto.AuthResponse;
import com.campus.d.rbac.dto.RoleResponse;
import com.campus.d.rbac.dto.UserProfileResponse;
import com.campus.d.rbac.dto.UserRolesResponse;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AuthService;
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
class AuthControllerTest {

    @Mock
    private AuthService authService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void registerReturnsCreatedToken() throws Exception {
        when(authService.register(any())).thenReturn(new AuthResponse("token", "Bearer", 7200, profile()));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "stu20260001",
                                  "password": "Student@123",
                                  "userNo": "20260001",
                                  "realName": "测试学生",
                                  "phone": "13800000001",
                                  "email": "stu@campus.edu.cn",
                                  "departmentId": 1,
                                  "userType": "STUDENT"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").value("token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(7200))
                .andExpect(jsonPath("$.user.id").value(101));
    }

    @Test
    void registerReturnsFieldErrorsForInvalidBody() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ab",
                                  "password": "short",
                                  "userNo": "20260001",
                                  "realName": "测试学生",
                                  "phone": "123",
                                  "email": "not-an-email",
                                  "departmentId": 1,
                                  "userType": "STUDENT"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());

        verifyNoInteractions(authService);
    }

    @Test
    void loginReturnsUnauthorizedForBadCredentials() throws Exception {
        when(authService.login(any()))
                .thenThrow(ApiException.unauthorized("AUTH_INVALID_CREDENTIALS", "用户名或密码错误"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"student01\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"));
    }

    @Test
    void meReturnsCurrentUser() throws Exception {
        authenticate(101L, "STUDENT");
        when(authService.profile(101L)).thenReturn(profile());

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(101))
                .andExpect(jsonPath("$.username").value("student01"));
    }

    @Test
    void meWithoutTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_MISSING"));

        verifyNoInteractions(authService);
    }

    @Test
    void rolesReturnsCurrentUserRoles() throws Exception {
        authenticate(102L, "TEACHER");
        when(authService.roles(any(CurrentUser.class)))
                .thenReturn(new UserRolesResponse(102L, List.of(new RoleResponse("TEACHER", "教师", "GLOBAL", null))));

        mockMvc.perform(get("/api/v1/auth/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(102))
                .andExpect(jsonPath("$.roles[0].roleCode").value("TEACHER"));
    }

    @Test
    void logoutPassesTokenToService() throws Exception {
        authenticate(101L, "STUDENT");

        mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer token-123"))
                .andExpect(status().isNoContent());

        verify(authService).logout("token-123");
    }

    private void authenticate(Long userId, String roleCode) {
        RoleAssignment role = new RoleAssignment();
        role.setRoleCode(roleCode);
        CurrentUser principal = new CurrentUser(userId, "user" + userId, List.of(role));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.authorities()));
    }

    private UserProfileResponse profile() {
        return new UserProfileResponse(
                101L, "student01", "20260001", "测试学生", "13800000001", "stu@campus.edu.cn", null, List.of(), null, null);
    }
}
