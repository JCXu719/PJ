package com.campus.d.notifyaudit;

import static com.campus.d.notifyaudit.NotifyContracts.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class NotifyServiceTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final AccountDirectory accounts = mock(AccountDirectory.class);
    private final NotifyService service = new NotifyService(new NotifySql(jdbc), new ObjectMapper(), accounts, List.of());

    @Test
    void replayReturnsTheOriginalReceiptWithoutCreatingNotifications() {
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(String.class)))
                .thenAnswer(invocation -> invocation.getArgument(1, MapSqlParameterSource.class).getValue("hash"));
        when(jdbc.queryForList(anyString(), any(MapSqlParameterSource.class), eq(Long.class))).thenReturn(List.of(21L, 22L));
        assertEquals(new NotificationReceipt(21L, List.of(21L, 22L)), service.submit(notification(List.of(11L, 10L))));
        verifyNoInteractions(accounts);
        verify(jdbc).update(contains("d_notification_submission"), any(MapSqlParameterSource.class));
        verify(jdbc, never()).update(contains("INSERT INTO d_notification("), any(MapSqlParameterSource.class));
    }

    @Test
    void conflictingRecipientSetAndDuplicateReceiversAreRejected() {
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(String.class))).thenReturn("another-hash");
        assertEquals("IDEMPOTENCY_CONFLICT", assertThrows(ApiException.class,
                () -> service.submit(notification(List.of(11L)))).getCode());
        assertEquals("INVALID_ARGUMENT", assertThrows(ApiException.class,
                () -> service.submit(notification(List.of(11L, 11L)))).getCode());
    }

    @Test
    void rejectsAnAuditThatPretendsAFailedOperationSucceeded() {
        var audit = new Audit("r", Source.M3, Business.REPAIR_ORDER, "2", 3L, null, 4L,
                "ASSIGN", "PENDING_DISPATCH", "ASSIGNED", "权限不足", Result.DENIED, OffsetDateTime.now());
        assertEquals("INVALID_ARGUMENT", assertThrows(ApiException.class, () -> service.append(audit)).getCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void restrictsAdminSearchByTheAuthenticatedAssignment() {
        var role = new RoleAssignment();
        role.setRoleCode("OPERATION_ADMIN");
        role.setScopeType("ROOM");
        role.setScopeRefId(15L);
        var scope = AdminScope.of(new CurrentUser(1L, "ops", List.of(role)));
        assertTrue(scope.includes(15L, null));
        assertFalse(scope.includes(14L, 15L));
        assertThrows(ApiException.class, () -> AdminScope.of(new CurrentUser(2L, "student", List.of())));
    }

    private static Notification notification(List<Long> ids) {
        return new Notification("r", Source.M3, Business.REPAIR_ORDER, "2", 3L, null,
                ids, "ASSIGN", "请查看工单");
    }
}
