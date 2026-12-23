package com.campus.app.config;

import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AuthService;
import com.campus.m2.ApplicationEligibility;
import java.util.function.Supplier;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

@Component
public class ClassroomSubmissionAuthorization implements AuthorizationManager<RequestAuthorizationContext> {
    private final AuthService authService;

    public ClassroomSubmissionAuthorization(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public AuthorizationDecision check(Supplier<Authentication> authentication, RequestAuthorizationContext context) {
        Authentication auth = authentication.get();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof CurrentUser user)) {
            return new AuthorizationDecision(false);
        }
        var profile = authService.profile(user.id());
        boolean allowed = profile.department() != null && profile.roles().stream()
                .anyMatch(role -> ApplicationEligibility.allows(profile.department().departmentId(),
                        role.roleCode(), role.scopeType(), role.scopeRefId()));
        return new AuthorizationDecision(allowed);
    }
}
