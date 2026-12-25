package com.campus.m2;

import com.campus.common.api.PageResponse;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.m2.ApprovalRules.Input;
import com.campus.m2.ApprovalRules.Rule;
import com.campus.m2.ApprovalRules.Toggle;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/approval-rules")
public class ApprovalRuleController {
    private final ApprovalRules rules;

    public ApprovalRuleController(ApprovalRules rules) {
        this.rules = rules;
    }

    @GetMapping
    public PageResponse<Rule> list(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return rules.list(user, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Rule create(@AuthenticationPrincipal CurrentUser user, @RequestBody Input input) {
        return rules.save(user, null, input);
    }

    @PutMapping("/{id}")
    public Rule edit(@AuthenticationPrincipal CurrentUser user, @PathVariable("id") String id, @RequestBody Input input) {
        return rules.save(user, ApprovalRules.id(id, "id"), input);
    }

    @PutMapping("/{id}/status")
    public Rule toggle(@AuthenticationPrincipal CurrentUser user, @PathVariable("id") String id, @RequestBody Toggle input) {
        return rules.toggle(user, ApprovalRules.id(id, "id"), input);
    }
}
