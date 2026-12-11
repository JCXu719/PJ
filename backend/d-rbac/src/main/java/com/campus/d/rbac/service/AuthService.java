package com.campus.d.rbac.service;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.Role;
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
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String DEFAULT_SCOPE = "GLOBAL";
    private static final String MAINTENANCE_WORKER = "MAINTENANCE_WORKER";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final DepartmentMapper departmentMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenBlacklist tokenBlacklist;
    private final UserProfileAssembler profileAssembler;

    public AuthService(
            UserMapper userMapper,
            RoleMapper roleMapper,
            DepartmentMapper departmentMapper,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TokenBlacklist tokenBlacklist,
            UserProfileAssembler profileAssembler) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.departmentMapper = departmentMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenBlacklist = tokenBlacklist;
        this.profileAssembler = profileAssembler;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (!MAINTENANCE_WORKER.equals(request.userType()) && request.departmentId() == null) {
            throw ApiException.validation("departmentId", "学生和教师必须选择所属院系");
        }
        if (request.departmentId() != null && departmentMapper.findById(request.departmentId()) == null) {
            throw ApiException.validation("departmentId", "所属院系不存在");
        }
        String username = request.username().trim();
        String userNo = request.userNo().trim();
        if (userMapper.countByUsername(username) > 0) {
            throw ApiException.conflict("USERNAME_EXISTS", "用户名已被占用");
        }
        if (userMapper.countByUserNo(userNo) > 0) {
            throw ApiException.conflict("USER_NO_EXISTS", "学号/工号已被占用");
        }
        Role role = roleMapper.findByCode(request.userType());
        if (role == null) {
            throw new IllegalStateException("角色未初始化：" + request.userType());
        }

        UserAccount user = new UserAccount();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setUserNo(userNo);
        user.setRealName(request.realName().trim());
        user.setPhone(request.phone().trim());
        user.setEmail(request.email().trim());
        user.setDepartmentId(request.departmentId());
        userMapper.insert(user);
        roleMapper.insertAssignment(user.getId(), role.getId(), DEFAULT_SCOPE, null);

        UserAccount saved = userMapper.findById(user.getId());
        return issueToken(saved == null ? user : saved);
    }

    public AuthResponse login(LoginRequest request) {
        UserAccount user = userMapper.findByUsername(request.username());
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("AUTH_INVALID_CREDENTIALS", "用户名或密码错误");
        }
        return issueToken(user);
    }

    public void logout(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            JwtService.ParsedToken parsed = jwtService.parse(token);
            tokenBlacklist.revoke(token, parsed.expiresAt());
        } catch (RuntimeException ignored) {
            // 无效或已过期凭证无需记录撤销
        }
    }

    @Transactional(readOnly = true)
    public UserProfileResponse profile(Long userId) {
        UserAccount user = userMapper.findById(userId);
        if (user == null) {
            throw ApiException.notFound("USER_NOT_FOUND", "用户不存在");
        }
        return profileAssembler.assemble(user);
    }

    public UserRolesResponse roles(CurrentUser currentUser) {
        List<RoleResponse> roles = currentUser.roles().stream()
                .map(profileAssembler::toRoleResponse)
                .toList();
        return new UserRolesResponse(currentUser.id(), roles);
    }

    private AuthResponse issueToken(UserAccount user) {
        JwtService.IssuedToken issued = jwtService.issue(user.getId(), user.getUsername());
        return new AuthResponse(
                issued.token(), "Bearer", issued.expiresInSeconds(), profileAssembler.assemble(user));
    }
}
