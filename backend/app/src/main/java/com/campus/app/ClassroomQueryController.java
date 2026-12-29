package com.campus.app;

import com.campus.common.api.PageResponse;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.m2.ApplicationQuery;
import com.campus.m2.ApplicationQueryService;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/classroom-applications")
public class ClassroomQueryController {
    private final ApplicationQueryService service;

    public ClassroomQueryController(ApplicationQueryService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<Map<String, Object>> list(@AuthenticationPrincipal CurrentUser user,
                                                   @RequestParam Map<String, String> params) {
        return service.list(query(user, params, false));
    }

    @GetMapping("/{applicationId}")
    public Map<String, Object> detail(@AuthenticationPrincipal CurrentUser user,
                                      @PathVariable("applicationId") String applicationId) {
        return service.detail(query(user, Map.of(), true), ApplicationQuery.positive(applicationId, "applicationId"));
    }

    private ApplicationQuery query(CurrentUser user, Map<String, String> params, boolean detail) {
        var grants = user.roles().stream().map(role -> new ApplicationQuery.Grant(
                role.getRoleCode(), role.getScopeType(), role.getScopeRefId())).toList();
        return ApplicationQuery.of(user.id(), grants, params, detail);
    }
}
