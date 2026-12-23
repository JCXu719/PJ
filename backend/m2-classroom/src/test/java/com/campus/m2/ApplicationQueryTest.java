package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.m2.ApplicationQuery.Grant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApplicationQueryTest {
    @Test
    void pairsEachRoleWithItsOwnScope() {
        var grants = List.of(new Grant("DEPARTMENT_APPROVER", "DEPARTMENT", 7L),
                new Grant("CLASSROOM_ADMIN", "ROOM", 8L), new Grant("TEACHER", "GLOBAL", null),
                new Grant("SUPER_ADMIN", "GLOBAL", null), new Grant("CLASSROOM_ADMIN", "DEPARTMENT", 9L));
        var q = ApplicationQuery.of(1, grants, Map.of("view", "approval"), false);
        assertFalse(q.global());
        assertNull(q.owner());
        assertEquals(Set.of(7L), q.departments());
        assertEquals(Set.of(8L), q.rooms());
        assertEquals(1L, ApplicationQuery.of(1, grants, Map.of(), true).owner());
        assertTrue(ApplicationQuery.of(1, grants, Map.of(), false).rooms().isEmpty());
    }

    @Test
    void deniesUnrelatedRolesAndInvalidFilters() {
        for (String role : List.of("SUPER_ADMIN", "OPERATION_ADMIN", "STUDENT", "TEACHER")) {
            assertThrows(ApiException.class, () -> ApplicationQuery.of(1,
                    List.of(new Grant(role, "GLOBAL", null)), Map.of("view", "approval"), false));
        }
        for (var params : List.of(Map.of("size", "101"), Map.of("roomId", "0"), Map.of("status", "BAD"),
                Map.of("from", "2030-01-01T08:00:00+08:00", "to", "2030-01-01T00:00:00Z"))) {
            assertThrows(ApiException.class, () -> ApplicationQuery.of(1,
                    List.of(new Grant("TEACHER", "GLOBAL", null)), params, false));
        }
    }
}
