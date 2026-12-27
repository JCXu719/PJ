package com.campus.m1;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.campus.common.exception.ApiException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class MaintenanceConstraintTest {

    @Test
    void applyIsIdempotentAndRejectsConflictingVersion() {
        MaintenanceConstraintMapper mapper = mock(MaintenanceConstraintMapper.class);
        MaintenanceConstraint constraint = new MaintenanceConstraint(mapper);
        LocalDateTime now = LocalDateTime.of(2026, 12, 24, 9, 0);

        when(mapper.lock("77")).thenReturn(new MaintenanceConstraint.Confirmation(1L, 10L, 1L, "ACTIVE"));
        var same = constraint.apply(77L, 10L, 1L, true, now);
        assertEquals("ACTIVE", same.status());
        verify(mapper, never()).update(anyLong(), anyLong(), any(), any());

        var upgraded = constraint.apply(77L, 10L, 2L, false, now);
        assertEquals("RELEASED", upgraded.status());
        verify(mapper).update(1L, 2L, "RELEASED", now);

        ApiException conflict = assertThrows(ApiException.class,
                () -> constraint.apply(77L, 10L, 1L, false, now));
        assertEquals("MAINTENANCE_CONFLICT", conflict.getCode());
    }
}
