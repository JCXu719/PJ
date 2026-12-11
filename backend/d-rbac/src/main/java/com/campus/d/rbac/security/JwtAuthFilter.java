package com.campus.d.rbac.security;

import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.domain.UserAccount;
import com.campus.d.rbac.mapper.RoleMapper;
import com.campus.d.rbac.mapper.UserMapper;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_CODE = "campus.auth.errorCode";
    public static final String AUTH_ERROR_MESSAGE = "campus.auth.errorMessage";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final TokenBlacklist tokenBlacklist;
    private final UserMapper userMapper;
    private final RoleMapper roleMapper;

    public JwtAuthFilter(
            JwtService jwtService,
            TokenBlacklist tokenBlacklist,
            UserMapper userMapper,
            RoleMapper roleMapper) {
        this.jwtService = jwtService;
        this.tokenBlacklist = tokenBlacklist;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        if (tokenBlacklist.isRevoked(token)) {
            markUnauthenticated(request, "AUTH_TOKEN_REVOKED", "登录凭证已失效，请重新登录");
            chain.doFilter(request, response);
            return;
        }

        JwtService.ParsedToken parsed;
        try {
            parsed = jwtService.parse(token);
        } catch (JwtException | IllegalArgumentException ex) {
            markUnauthenticated(request, "AUTH_TOKEN_INVALID", "登录凭证无效或已过期");
            chain.doFilter(request, response);
            return;
        }

        UserAccount user = userMapper.findById(parsed.userId());
        if (user == null) {
            markUnauthenticated(request, "AUTH_TOKEN_INVALID", "登录凭证无效或已过期");
            chain.doFilter(request, response);
            return;
        }

        List<RoleAssignment> roles = roleMapper.findAssignmentsByUserId(user.getId());
        CurrentUser principal = new CurrentUser(user.getId(), user.getUsername(), roles);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        chain.doFilter(request, response);
    }

    private void markUnauthenticated(HttpServletRequest request, String code, String message) {
        SecurityContextHolder.clearContext();
        request.setAttribute(AUTH_ERROR_CODE, code);
        request.setAttribute(AUTH_ERROR_MESSAGE, message);
    }
}
