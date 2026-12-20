package com.campus.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ApplicationEligibilityTest {
    @ParameterizedTest
    @CsvSource({
        "2, TEACHER, GLOBAL, , true",
        "2, TEACHER, DEPARTMENT, 2, true",
        "2, TEACHER, DEPARTMENT, 1, false",
        "2, TEACHER, DEPARTMENT, , false",
        "2, TEACHER, GLOBAL, 2, false",
        "2, TEACHER, ROOM, 2, false",
        "2, STUDENT, GLOBAL, , false",
        "2, SUPER_ADMIN, GLOBAL, , false",
        "2, DEPARTMENT_APPROVER, DEPARTMENT, 2, false",
        ", TEACHER, GLOBAL, , false",
        "0, TEACHER, GLOBAL, , false"
    })
    void checksTeacherGrant(Long departmentId, String role, String scope, Long scopeId, boolean expected) {
        assertEquals(expected, ApplicationEligibility.allows(departmentId, role, scope, scopeId));
    }
}
