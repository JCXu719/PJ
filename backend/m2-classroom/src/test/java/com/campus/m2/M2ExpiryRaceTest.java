package com.campus.m2;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import static org.mockito.Mockito.*;

class M2ExpiryRaceTest {
    @Test
    void lostVersionRaceCannotCloseTasksOrGenerateEvents() {
        var db = mock(JdbcTemplate.class);
        var events = mock(ApplicationEvents.class);
        var expiry = new ApplicationExpiry(db, mock(PlatformTransactionManager.class), events);
        // Zero rows means another transaction advanced the version after the scan.
        expiry.expire(new ApplicationExpiry.Candidate(901, 5, "资源确认中", true));
        verify(db).update(contains("WHERE id=? AND version=? AND status=? AND deadline_at<=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())"),
                eq(1), eq(true), eq(901L), eq(5), eq("资源确认中"));
        verifyNoMoreInteractions(db, events);
    }
}
