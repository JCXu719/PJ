package com.campus.app.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.service.SpaceAuditPort;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SpaceAuditAdapterTest {

    @Test
    void appendMapsAllFieldsAndReturnsReceiptId() {
        NotifyService notifyService = mock(NotifyService.class);
        when(notifyService.append(any(NotifyContracts.Audit.class)))
                .thenReturn(new NotifyContracts.AuditWrite(new NotifyContracts.AuditReceipt(42L), true));

        SpaceAuditAdapter adapter = new SpaceAuditAdapter(notifyService);
        OffsetDateTime occurredAt = OffsetDateTime.of(2026, 12, 17, 18, 20, 0, 0, ZoneOffset.ofHours(8));
        var event = new SpaceAuditPort.Event(
                "req-001", "D", "ROOM", "101", 101L, 1L, 9L,
                "CREATE_ROOM", null, "NORMAL", "登记空间", "SUCCESS", occurredAt);

        long receiptId = adapter.append(event);

        assertEquals(42L, receiptId);
        ArgumentCaptor<NotifyContracts.Audit> captor = ArgumentCaptor.forClass(NotifyContracts.Audit.class);
        verify(notifyService).append(captor.capture());
        NotifyContracts.Audit sent = captor.getValue();
        assertEquals("req-001", sent.requestKey());
        assertEquals(NotifyContracts.Source.D, sent.sourceModule());
        assertEquals(NotifyContracts.Business.ROOM, sent.businessType());
        assertEquals("101", sent.businessId());
        assertEquals(101L, sent.roomId());
        assertEquals(1L, sent.departmentId());
        assertEquals(9L, sent.operatorId());
        assertEquals("CREATE_ROOM", sent.action());
        assertNull(sent.beforeStatus());
        assertEquals("NORMAL", sent.afterStatus());
        assertEquals("登记空间", sent.detail());
        assertEquals(NotifyContracts.Result.SUCCESS, sent.result());
        assertEquals(occurredAt, sent.occurredAt());
    }
}
