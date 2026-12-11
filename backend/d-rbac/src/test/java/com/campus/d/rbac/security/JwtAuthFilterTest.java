package com.campus.d.rbac.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.campus.d.rbac.mapper.RoleMapper;
import com.campus.d.rbac.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private TokenBlacklist tokenBlacklist;

    @Mock
    private UserMapper userMapper;

    @Mock
    private RoleMapper roleMapper;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void revokedTokenStillReachesPublicEndpoint() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(jwtService, tokenBlacklist, userMapper, roleMapper);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer mock-token-student01");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        when(tokenBlacklist.isRevoked("mock-token-student01")).thenReturn(true);

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertTrue(chain.getRequest() != null);
        assertEquals("AUTH_TOKEN_REVOKED", request.getAttribute(JwtAuthFilter.AUTH_ERROR_CODE));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void malformedTokenIsRecordedWithoutBlockingChain() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(jwtService, tokenBlacklist, userMapper, roleMapper);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/users");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        when(tokenBlacklist.isRevoked("not-a-jwt")).thenReturn(false);
        when(jwtService.parse("not-a-jwt")).thenThrow(new IllegalArgumentException("bad token"));

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertTrue(chain.getRequest() != null);
        assertEquals("AUTH_TOKEN_INVALID", request.getAttribute(JwtAuthFilter.AUTH_ERROR_CODE));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
