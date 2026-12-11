package com.campus.d.rbac.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.Department;
import com.campus.d.rbac.domain.Role;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.domain.UserAccount;
import com.campus.d.rbac.dto.AuthResponse;
import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.dto.RegisterRequest;
import com.campus.d.rbac.dto.RoleResponse;
import com.campus.d.rbac.dto.UserProfileResponse;
import com.campus.d.rbac.dto.UserRolesResponse;
import com.campus.d.rbac.mapper.DepartmentMapper;
import com.campus.d.rbac.mapper.RoleMapper;
import com.campus.d.rbac.mapper.UserMapper;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.security.JwtService;
import com.campus.d.rbac.security.TokenBlacklist;
import io.jsonwebtoken.JwtException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private TokenBlacklist tokenBlacklist;
    @Mock
    private UserProfileAssembler profileAssembler;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                userMapper, roleMapper, departmentMapper, passwordEncoder, jwtService, tokenBlacklist, profileAssembler);
    }

    @Test
    void registerStudentCreatesUserWithHashedPasswordAndDefaultRole() {
        RegisterRequest request = new RegisterRequest(
                " newstu ", "Student@123", "20269999", "新同学", "13800009999", "new@campus.edu.cn", 1L, "STUDENT");
        when(departmentMapper.findById(1L)).thenReturn(department(1L));
        when(userMapper.countByUsername("newstu")).thenReturn(0L);
        when(userMapper.countByUserNo("20269999")).thenReturn(0L);
        when(roleMapper.findByCode("STUDENT")).thenReturn(role(1L, "STUDENT"));
        when(passwordEncoder.encode("Student@123")).thenReturn("encoded");
        doAnswer(invocation -> {
            invocation.getArgument(0, UserAccount.class).setId(101L);
            return 1;
        }).when(userMapper).insert(any(UserAccount.class));
        UserAccount saved = user(101L, "newstu");
        when(userMapper.findById(101L)).thenReturn(saved);
        when(jwtService.issue(101L, "newstu")).thenReturn(issuedToken());
        UserProfileResponse profile = profile(101L);
        when(profileAssembler.assemble(saved)).thenReturn(profile);

        AuthResponse response = authService.register(request);

        assertEquals("token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(7200, response.expiresIn());
        assertEquals(profile, response.user());
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userMapper).insert(captor.capture());
        assertEquals("newstu", captor.getValue().getUsername());
        assertEquals("encoded", captor.getValue().getPasswordHash());
        assertEquals(1L, captor.getValue().getDepartmentId());
        verify(roleMapper).insertAssignment(101L, 1L, "GLOBAL", null);
    }

    @Test
    void registerRejectsDuplicateUsername() {
        RegisterRequest request = new RegisterRequest(
                "newstu", "Student@123", "20269999", "新同学", "13800009999", "new@campus.edu.cn", null,
                "MAINTENANCE_WORKER");
        when(userMapper.countByUsername("newstu")).thenReturn(1L);

        ApiException ex = assertThrows(ApiException.class, () -> authService.register(request));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("USERNAME_EXISTS", ex.getCode());
    }

    @Test
    void registerRejectsStudentWithoutDepartment() {
        RegisterRequest request = new RegisterRequest(
                "newstu", "Student@123", "20269999", "新同学", "13800009999", "new@campus.edu.cn", null, "STUDENT");

        ApiException ex = assertThrows(ApiException.class, () -> authService.register(request));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals("departmentId", ex.getFieldErrors().get(0).field());
        verifyNoInteractions(userMapper);
    }

    @Test
    void registerAllowsMaintenanceWorkerWithoutDepartment() {
        RegisterRequest request = new RegisterRequest(
                "worker09", "Worker@123", "W202609", "维修九", "13900009999", "worker09@campus.edu.cn", null,
                "MAINTENANCE_WORKER");
        when(userMapper.countByUsername("worker09")).thenReturn(0L);
        when(userMapper.countByUserNo("W202609")).thenReturn(0L);
        when(roleMapper.findByCode("MAINTENANCE_WORKER")).thenReturn(role(6L, "MAINTENANCE_WORKER"));
        when(passwordEncoder.encode("Worker@123")).thenReturn("encoded");
        doAnswer(invocation -> {
            invocation.getArgument(0, UserAccount.class).setId(205L);
            return 1;
        }).when(userMapper).insert(any(UserAccount.class));
        UserAccount saved = user(205L, "worker09");
        when(userMapper.findById(205L)).thenReturn(saved);
        when(jwtService.issue(205L, "worker09")).thenReturn(issuedToken());
        when(profileAssembler.assemble(saved)).thenReturn(profile(205L));

        AuthResponse response = authService.register(request);

        assertEquals(205L, response.user().id());
        verify(roleMapper).insertAssignment(205L, 6L, "GLOBAL", null);
    }

    @Test
    void loginReturnsTokenForValidCredentials() {
        UserAccount user = user(101L, "student01");
        user.setPasswordHash("hash");
        when(userMapper.findByUsername("student01")).thenReturn(user);
        when(passwordEncoder.matches("Demo@123", "hash")).thenReturn(true);
        when(jwtService.issue(101L, "student01")).thenReturn(issuedToken());
        when(profileAssembler.assemble(user)).thenReturn(profile(101L));

        AuthResponse response = authService.login(new LoginRequest("student01", "Demo@123"));

        assertEquals("token", response.accessToken());
        assertEquals(profile(101L), response.user());
    }

    @Test
    void loginRejectsWrongPasswordWithSameMessageAsUnknownUser() {
        UserAccount user = user(101L, "student01");
        user.setPasswordHash("hash");
        when(userMapper.findByUsername("student01")).thenReturn(user);
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        ApiException ex = assertThrows(
                ApiException.class, () -> authService.login(new LoginRequest("student01", "wrong")));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("AUTH_INVALID_CREDENTIALS", ex.getCode());
        assertEquals("用户名或密码错误", ex.getMessage());
    }

    @Test
    void loginRejectsUnknownUser() {
        when(userMapper.findByUsername("nobody")).thenReturn(null);

        ApiException ex = assertThrows(
                ApiException.class, () -> authService.login(new LoginRequest("nobody", "Demo@123")));

        assertEquals("AUTH_INVALID_CREDENTIALS", ex.getCode());
    }

    @Test
    void logoutRevokesTokenUntilExpiry() {
        Instant expiresAt = Instant.now().plusSeconds(120);
        when(jwtService.parse("token")).thenReturn(new JwtService.ParsedToken(101L, "student01", expiresAt));

        authService.logout("token");

        verify(tokenBlacklist).revoke("token", expiresAt);
    }

    @Test
    void logoutIgnoresInvalidToken() {
        when(jwtService.parse("broken")).thenThrow(new JwtException("broken"));

        assertDoesNotThrow(() -> authService.logout("broken"));

        verifyNoInteractions(tokenBlacklist);
    }

    @Test
    void profileReturnsUserOrThrowsNotFound() {
        UserAccount user = user(101L, "student01");
        when(userMapper.findById(101L)).thenReturn(user);
        when(profileAssembler.assemble(user)).thenReturn(profile(101L));

        assertEquals(profile(101L), authService.profile(101L));

        when(userMapper.findById(999L)).thenReturn(null);
        ApiException ex = assertThrows(ApiException.class, () -> authService.profile(999L));
        assertEquals("USER_NOT_FOUND", ex.getCode());
    }

    @Test
    void rolesReturnsCurrentUserAssignments() {
        RoleAssignment assignment = assignment("TEACHER", "教师", "GLOBAL", null);
        RoleResponse roleResponse = new RoleResponse("TEACHER", "教师", "GLOBAL", null);
        when(profileAssembler.toRoleResponse(assignment)).thenReturn(roleResponse);

        UserRolesResponse response =
                authService.roles(new CurrentUser(102L, "teacher01", List.of(assignment)));

        assertEquals(102L, response.userId());
        assertEquals(List.of(roleResponse), response.roles());
    }

    private JwtService.IssuedToken issuedToken() {
        return new JwtService.IssuedToken("token", 7200, Instant.now().plusSeconds(7200));
    }

    private UserAccount user(Long id, String username) {
        UserAccount user = new UserAccount();
        user.setId(id);
        user.setUsername(username);
        user.setUserNo("20260001");
        user.setRealName("测试用户");
        user.setPhone("13800000001");
        user.setEmail("user@campus.edu.cn");
        return user;
    }

    private Department department(Long id) {
        Department department = new Department();
        department.setId(id);
        department.setDepartmentCode("CS");
        department.setDepartmentName("计算机学院");
        return department;
    }

    private Role role(Long id, String code) {
        Role role = new Role();
        role.setId(id);
        role.setRoleCode(code);
        role.setRoleName(code);
        return role;
    }

    private UserProfileResponse profile(Long id) {
        return new UserProfileResponse(
                id, "student01", "20260001", "测试用户", "13800000001", "user@campus.edu.cn", null, List.of(), null, null);
    }

    private RoleAssignment assignment(String code, String name, String scopeType, Long scopeRefId) {
        RoleAssignment assignment = new RoleAssignment();
        assignment.setRoleCode(code);
        assignment.setRoleName(name);
        assignment.setScopeType(scopeType);
        assignment.setScopeRefId(scopeRefId);
        return assignment;
    }
}
