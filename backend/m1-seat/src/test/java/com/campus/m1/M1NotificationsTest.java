package com.campus.m1;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class M1NotificationsTest {
    private final M1Store store = mock(M1Store.class);
    private final NotifyService notify = mock(NotifyService.class);
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 28, 9, 45);
    private final M1Notifications sync = new M1Notifications(store, Optional.of(notify));

    @Test
    void timeoutRechecksTheInclusiveDeadlineAfterLocking() {
        var row = new M1Contracts.ReservationRow(7, "deadline", 101, 10, 100, now.minusMinutes(15),
                now.plusMinutes(45), "PENDING_CHECKIN", null, null, null, null, null, now.minusHours(1));
        when(store.findTimedOutPending(any())).thenReturn(List.of(row));
        when(store.findReservationById(7, true)).thenReturn(row);
        var zone = M1Contracts.BEIJING;
        for (int seconds = 0; seconds <= 1; seconds++) {
            var clock = Clock.fixed(now.plusSeconds(seconds).atZone(zone).toInstant(), zone);
            new M1ScheduledJobs(store, mock(RoomService.class), Optional.of(notify), mock(SeatService.class),
                    mock(TransactionTemplate.class), clock).processTimeoutsAndCompletions();
            verify(store, times(seconds)).cancelReservation(eq(7L), eq("NO_SHOW"), anyString(), any(), isNull());
        }
    }

    private void submit() {
        M1Notifications.enqueue(store, Optional.of(notify), 7, 101, 10, null, "PRE_START", "提醒", now);
    }

    @Test
    void duplicateClaimDoesNotSubmitAgainOrAssumeDelivery() {
        when(store.claimNotification(7, 101, "PRE_START", "提醒", now)).thenReturn(true, false);
        submit();
        submit();
        verify(notify).submitInSavepoint(argThat(n -> "m1-remind:PRE_START:7".equals(n.requestKey())));
        verify(store, never()).finishNotification(anyLong(), anyString(), any(), any());
    }

    @Test
    void submissionFailureIsTerminal() {
        when(store.claimNotification(7, 101, "PRE_START", "提醒", now)).thenReturn(true, false);
        when(notify.submitInSavepoint(any())).thenThrow(new IllegalStateException());
        submit();
        submit();
        verify(notify).submitInSavepoint(any());
        verify(store).finishNotification(7, "PRE_START", null, "通知提交失败");
    }

    @Test
    void onlyMatchingFinalReceiptsUpdateTheRow() {
        when(store.pendingNotifications(0)).thenReturn(List.of(
                new M1Store.PendingNotification(1, 7, 101, "PRE_START"),
                new M1Store.PendingNotification(2, 8, 101, "PRE_START"),
                new M1Store.PendingNotification(3, 9, 101, "PRE_START"),
                new M1Store.PendingNotification(4, 10, 101, "PRE_START")));
        when(notify.deliveryResults(any(), anyList())).thenReturn(Map.of(
                M1Notifications.key(7, "PRE_START"), new NotifyService.DeliveryResult(101, now, null),
                M1Notifications.key(8, "PRE_START"), new NotifyService.DeliveryResult(101, null, "投递失败"),
                M1Notifications.key(9, "PRE_START"), new NotifyService.DeliveryResult(201, now, null)));
        sync.syncReceipts();
        verify(store).finishNotification(7, "PRE_START", now, null);
        verify(store).finishNotification(8, "PRE_START", null, "投递失败");
        verify(store, times(2)).finishNotification(anyLong(), anyString(), any(), any());
    }
}
