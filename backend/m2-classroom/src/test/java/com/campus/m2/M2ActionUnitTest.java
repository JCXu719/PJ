package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.security.CurrentUser;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class M2ActionUnitTest {
    @Test
    void preventsSelfApprovalAndScopeMismatch() {
        var grant = new RoleAssignment();
        grant.setRoleCode("DEPARTMENT_APPROVER");
        grant.setScopeType("DEPARTMENT");
        grant.setScopeRefId(7L);
        var app = new ApplicationActions.Application(1, 102, 7, 9, "待审批", 0, 1, "未占用");
        var task = new ApplicationActions.Task(2, 1, 3, "院系", 7, "待处理");
        assertThrows(ApiException.class, () -> ApplicationActions.checkAccess(
                new CurrentUser(102L, "owner", List.of(grant)), app, task));
        grant.setScopeRefId(8L);
        assertThrows(ApiException.class, () -> ApplicationActions.checkAccess(
                new CurrentUser(103L, "reviewer", List.of(grant)), app, task));
    }

    @Test
    void rejectionRequiresNonBlankOpinion() {
        assertThrows(ApiException.class, () -> ApplicationActions.validate(0, "  ", "opinion", true));
        assertThrows(ApiException.class, () -> ApplicationActions.validate(1, "字".repeat(501), "opinion", true));
        assertFalse(ApplicationActions.needsRelease(
                new ApplicationActions.Application(1, 102, 1, 9, "待审批", 0, 1, "未占用")));
    }

    @Test
    void cancellationChecksBothOwnershipAndCurrentRole() {
        var app = new ApplicationActions.Application(1, 102, 7, 9, "已批准", 1, 0, "已占用");
        var grant = new RoleAssignment();
        grant.setRoleCode("TEACHER");
        assertThrows(ApiException.class, () -> ApplicationActions.checkOwner(
                new CurrentUser(105L, "other", List.of(grant)), app));
        assertThrows(ApiException.class, () -> ApplicationActions.checkOwner(
                new CurrentUser(102L, "former", List.of()), app));
        assertTrue(ApplicationActions.needsRelease(app));
    }
}
