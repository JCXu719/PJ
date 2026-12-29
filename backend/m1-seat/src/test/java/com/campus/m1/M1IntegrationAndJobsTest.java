package com.campus.m1;

import static com.campus.m1.M1Contracts.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.campus.common.exception.ApiException;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import com.campus.d.space.service.SpaceReservationPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

class M1IntegrationAndJobsTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-24T01:20:00Z"), BEIJING); // 09:20
    private final LocalDate today = LocalDate.of(2026, 12, 24);

    @Test
    void scheduledJobCancelsTimedOutPendingAndTriggers7DayRestrictionOnThirdMonthlyViolation() {
        M1Store store = mock(M1Store.class);
        RoomService roomService = mock(RoomService.class);
        M1ScheduledJobs jobs = new M1ScheduledJobs(store, roomService, Optional.empty(),
                mock(SeatService.class), mock(TransactionTemplate.class), fixedClock);

        ReservationRow timedOut = new ReservationRow(30L, "k", 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(9, 0)), LocalDateTime.of(today, LocalTime.of(11, 0)),
                "PENDING_CHECKIN", null, null, null, null, null, LocalDateTime.of(today, LocalTime.of(8, 0)));
        when(store.findTimedOutPending(LocalDateTime.of(today, LocalTime.of(9, 5)))).thenReturn(List.of(timedOut));
        when(store.findReservationById(30L, true)).thenReturn(timedOut);
        when(store.countMonthlyValidViolations(eq(101L), any(), any())).thenReturn(3);

        jobs.processTimeoutsAndCompletions();

        verify(store).completeEndedCheckedIn(any());
        verify(store).cancelReservation(eq(30L), eq("NO_SHOW"), anyString(), any(), isNull());
        verify(store).releaseConstraint(eq("M1"), eq("30"), any(), eq("NO_SHOW"));
        verify(store).insertViolationIgnore(eq(30L), eq(101L), eq(LocalDateTime.of(today, LocalTime.of(9, 15))));
        verify(store).upsertRestriction(eq(101L), eq("MONTHLY_NO_SHOW"), eq(LocalDate.of(2026, 12, 1)), eq(30L),
                eq(LocalDateTime.of(today, LocalTime.of(9, 20))),
                eq(LocalDateTime.of(today.plusDays(7), LocalTime.of(9, 20))));
    }

    @Test
    void spaceReservationAdapterBlocksRetireWhenActiveAndCancelsPendingOnDisable() {
        M1Store store = mock(M1Store.class);
        RoomService roomService = mock(RoomService.class);
        M1SpaceReservationAdapter adapter = new M1SpaceReservationAdapter(store, roomService, Optional.empty(), fixedClock);

        ReservationRow active = new ReservationRow(40L, "k", 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(10, 0)), LocalDateTime.of(today, LocalTime.of(12, 0)),
                "PENDING_CHECKIN", null, null, null, null, null, LocalDateTime.of(today, LocalTime.of(8, 0)));
        when(store.lockActiveReservationsForResource(eq(10L), isNull(), any())).thenReturn(List.of(active));

        assertEquals(SpaceReservationPort.Decision.ACTIVE_RESERVATIONS,
                adapter.coordinate(10L, null, ResourceStatus.NORMAL, ResourceStatus.RETIRED));

        assertEquals(SpaceReservationPort.Decision.READY,
                adapter.coordinate(10L, null, ResourceStatus.NORMAL, ResourceStatus.DISABLED));
        verify(store).cancelReservation(eq(40L), eq("ROOM_DISABLED"), anyString(), any(), isNull());
        verify(store).releaseConstraint(eq("M1"), eq("40"), any(), eq("ROOM_DISABLED"));
    }

    @Test
    void m2ClassroomOccupationRejectsCheckedInAndCancelsPending() {
        M1Store store = mock(M1Store.class);
        RoomService roomService = mock(RoomService.class);
        ClassroomOccupationService service = new ClassroomOccupationService(store, roomService, Optional.empty(), fixedClock);

        LocalDateTime start = LocalDateTime.of(today, LocalTime.of(14, 0));
        LocalDateTime end = LocalDateTime.of(today, LocalTime.of(16, 0));

        ReservationRow checkedIn = new ReservationRow(61L, "k1", 101L, 10L, 100L, start, end,
                "CHECKED_IN", start, null, null, null, null, start.minusHours(1));
        when(store.lockOverlappingRoomReservations(10L, start, end)).thenReturn(List.of(checkedIn));
        ApiException conflict = assertThrows(ApiException.class,
                () -> service.occupyRoom("M2-001", 10L, start, end, 2L));
        assertEquals("ROOM_HAS_CHECKED_IN_RESERVATIONS", conflict.getCode());

        ReservationRow pending = new ReservationRow(62L, "k2", 102L, 10L, 101L, start, end,
                "PENDING_CHECKIN", null, null, null, null, null, start.minusHours(1));
        when(store.lockOverlappingRoomReservations(10L, start, end)).thenReturn(List.of(pending));
        var result = service.occupyRoom("M2-002", 10L, start, end, 2L);
        assertEquals(1, result.cancelledPendingCount());
        assertEquals("ACTIVE", result.status());
        verify(store).upsertM2Constraint(10L, "M2-002", start, end);
    }

    @Test
    void m2ClassroomOccupationRejectsM3MaintenanceAndOtherM2Lock() {
        M1Store store = mock(M1Store.class);
        RoomService roomService = mock(RoomService.class);
        ClassroomOccupationService service = new ClassroomOccupationService(store, roomService, Optional.empty(), fixedClock);

        LocalDateTime start = LocalDateTime.of(today, LocalTime.of(14, 0));
        LocalDateTime end = LocalDateTime.of(today, LocalTime.of(16, 0));

        ConstraintRow m3Lock = new ConstraintRow(1L, 10L, null, "M3", "WO-99", 1L, start.minusHours(1), null, "ACTIVE");
        when(store.findActiveConstraintsInRange(start, end, 10L)).thenReturn(List.of(m3Lock));
        ApiException maintenanceErr = assertThrows(ApiException.class,
                () -> service.occupyRoom("M2-003", 10L, start, end, 2L));
        assertEquals("ROOM_UNDER_MAINTENANCE", maintenanceErr.getCode());

        ConstraintRow otherM2 = new ConstraintRow(2L, 10L, null, "M2", "M2-001", 1L, start, end, "ACTIVE");
        when(store.findActiveConstraintsInRange(start, end, 10L)).thenReturn(List.of(otherM2));
        ApiException occupiedErr = assertThrows(ApiException.class,
                () -> service.occupyRoom("M2-003", 10L, start, end, 2L));
        assertEquals("ROOM_ALREADY_OCCUPIED", occupiedErr.getCode());
    }
}
