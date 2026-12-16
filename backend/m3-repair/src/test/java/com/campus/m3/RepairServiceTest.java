package com.campus.m3;

import static com.campus.m3.RepairContracts.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.security.CurrentUser;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class RepairServiceTest {
    private final RepairStore store = mock(RepairStore.class);
    private final RepairEvents events = mock(RepairEvents.class);
    private final RepairAttachments attachments = mock(RepairAttachments.class);
    private final RepairService service = new RepairService(store, events, attachments, "test-contact-key");

    @Test
    void cancellationIsBlockedOnceTheWorkerHasRequestedTheRoomRestriction() {
        when(store.order(1, true)).thenReturn(order(Status.STARTING, 7L, 2));
        var error = assertThrows(ApiException.class,
                () -> service.cancel(user(4, "STUDENT"), 1, new Cancellation("误报")));
        assertEquals("REPAIR_STATE_CONFLICT", error.getCode());
        verifyNoInteractions(events, attachments);
    }

    @Test
    void aWorkerCannotCompleteSomeoneElsesRepair() {
        when(store.order(1, true)).thenReturn(order(Status.PROCESSING, 7L, 2));
        var error = assertThrows(ApiException.class,
                () -> service.complete(user(8, "MAINTENANCE_WORKER"), 1, new Completion("已完成", List.of())));
        assertEquals("AUTH_FORBIDDEN", error.getCode());
        verifyNoInteractions(events, attachments);
    }

    @Test
    void aReworkDecisionMustIncludeAReason() {
        when(store.order(1, true)).thenReturn(order(Status.PENDING_ACCEPTANCE, 7L, 3));
        assertEquals("VALIDATION_ERROR", assertThrows(ApiException.class,
                () -> service.accept(user(4, "STUDENT"), 1, new Acceptance(false, "  "))).getCode());
        verifyNoInteractions(events, attachments);
    }

    @Test
    void rejectsNonImageEvidence() {
        assertThrows(ApiException.class, () -> RepairAttachments.imageType("not an image file".getBytes()));
    }

    private static CurrentUser user(long id, String code) {
        var role = new RoleAssignment();
        role.setRoleCode(code);
        return new CurrentUser(id, "fixture", List.of(role));
    }

    private static RepairStore.Order order(Status status, long worker, int phaseSeq) {
        var time = LocalDateTime.of(2026, 12, 15, 10, 0);
        return new RepairStore.Order(1, "WO-1", 4, 5, null, "灯具", "LIGHTING", "东侧", "损坏",
                status, worker, 4, "REPAIR", phaseSeq, time, time.plusHours(1), 1440, 2880,
                1440, 1, 1, "BLOCK_PENDING", time, null, null);
    }
}
