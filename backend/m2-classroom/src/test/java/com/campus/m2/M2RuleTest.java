package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.security.CurrentUser;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class M2RuleTest {
    @Test
    void neverCombinesScopeAndRoleFromDifferentGrants() {
        var admin = new RoleAssignment();
        admin.setRoleCode("OPERATION_ADMIN");
        admin.setScopeType("DEPARTMENT");
        admin.setScopeRefId(1L);
        var teacher = new RoleAssignment();
        teacher.setRoleCode("TEACHER");
        teacher.setScopeType("GLOBAL");
        var user = new CurrentUser(1L, "test", List.of(admin, teacher));
        assertThrows(ApiException.class, () -> ApprovalRules.authorize(user));
    }

    @Test
    void rejectsEmptyStepsAndOverflowingIds() {
        assertThrows(ApiException.class, () -> ApprovalRules.validate(
                new ApprovalRules.Input("code", "name", null, null, 60, List.of(), null)));
        assertThrows(ApiException.class, () -> ApprovalRules.id("9223372036854775808", "roomId"));
        assertEquals(Long.MAX_VALUE, ApprovalRules.id("9223372036854775807", "roomId"));
    }
}
