package com.campus.m2;

import com.campus.d.rbac.service.AccountDirectory;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ApproverDirectory {
    private final AccountDirectory accounts;

    public ApproverDirectory(AccountDirectory accounts) {
        this.accounts = accounts;
    }

    // Fixed ids from R__init_sys_role.sql, also stored in the approval snapshot.
    public List<Long> eligible(long roleId, Long scope) {
        String role = switch ((int) roleId) {
            case 3 -> "DEPARTMENT_APPROVER";
            case 4 -> "CLASSROOM_ADMIN";
            default -> throw new IllegalArgumentException("未知审批角色");
        };
        String type = roleId == 3 ? "DEPARTMENT" : "ROOM";
        return accounts.withRole(role).stream().map(AccountDirectory.Account::id)
                .filter(id -> accounts.roles(id).stream().anyMatch(g -> role.equals(g.getRoleCode())
                        && (("GLOBAL".equals(g.getScopeType()) && g.getScopeRefId() == null)
                        || (scope != null && type.equals(g.getScopeType()) && scope.equals(g.getScopeRefId())))))
                .distinct().sorted().toList();
    }

    List<Long> operationsAdmins() {
        return accounts.withRole("OPERATION_ADMIN").stream().map(AccountDirectory.Account::id)
                .filter(id -> accounts.roles(id).stream().anyMatch(g -> "OPERATION_ADMIN".equals(g.getRoleCode())
                        && "GLOBAL".equals(g.getScopeType()) && g.getScopeRefId() == null))
                .distinct().toList();
    }
}
