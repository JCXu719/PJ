package com.campus.d.rbac.security;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

public record CurrentUser(Long id, String username, List<RoleAssignment> roles) {

    public boolean hasRole(String roleCode) {
        return roles != null && roles.stream().anyMatch(role -> roleCode.equals(role.getRoleCode()));
    }

    public Collection<? extends GrantedAuthority> authorities() {
        if (roles == null) {
            return List.of();
        }
        return roles.stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role.getRoleCode()))
                .toList();
    }

    public static CurrentUser get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CurrentUser user) {
            return user;
        }
        throw ApiException.unauthorized("AUTH_TOKEN_MISSING", "未提供登录凭证");
    }
}
