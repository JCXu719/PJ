package com.campus.m2;

import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.service.AccountDirectory;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class M2DirectoryTest {
    @Test
    void matchesScopeOnSameGrant() {
        var accounts = mock(AccountDirectory.class);
        var role = new RoleAssignment();
        role.setRoleCode("DEPARTMENT_APPROVER");
        role.setScopeType("DEPARTMENT");
        role.setScopeRefId(7L);
        when(accounts.withRole("DEPARTMENT_APPROVER"))
                .thenReturn(List.of(new AccountDirectory.Account(103, "审核", null, 7L)));
        when(accounts.roles(103)).thenReturn(List.of(role));
        var directory = new ApproverDirectory(accounts);
        assertEquals(List.of(103L), directory.eligible(3, 7L));
        assertTrue(directory.eligible(3, 8L).isEmpty());
        assertTrue(directory.eligible(3, null).isEmpty());
    }
}
