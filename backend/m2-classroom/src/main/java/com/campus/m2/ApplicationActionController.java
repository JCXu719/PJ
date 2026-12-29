package com.campus.m2;

import com.campus.d.rbac.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/classroom-applications/{id}")
public class ApplicationActionController {
    private final ApplicationActions actions;

    public ApplicationActionController(ApplicationActions actions) {
        this.actions = actions;
    }

    @PostMapping("/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@AuthenticationPrincipal CurrentUser user, @PathVariable("id") String id,
                        @RequestBody ApplicationActions.Decision input) {
        actions.approve(user, ApplicationQuery.positive(id, "applicationId"), input);
    }

    @PostMapping("/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@AuthenticationPrincipal CurrentUser user, @PathVariable("id") String id,
                       @RequestBody ApplicationActions.Decision input) {
        actions.reject(user, ApplicationQuery.positive(id, "applicationId"), input);
    }

    @PostMapping("/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable("id") String id,
                       @RequestBody ApplicationActions.Cancellation input) {
        actions.cancel(user, ApplicationQuery.positive(id, "applicationId"), input);
    }
}
