package com.campus.m1;

import static com.campus.m1.M1Contracts.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.RoomType;
import com.campus.d.space.dto.OpeningTimeDTO;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.dto.SeatDetailDTO;
import com.campus.d.space.dto.SeatSummaryDTO;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class M1ReservationServiceTest {

    private M1Store store;
    private RoomService roomService;
    private SeatService seatService;
    private AccountDirectory accounts;
    private M1ReservationService service;

    // Fixed time: 2026-12-24 08:00:00 +08:00 (Thursday, weekday=4)
    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), BEIJING);
    private final LocalDate today = LocalDate.of(2026, 12, 24);
    private final CurrentUser student = user(101L, "student01", "STUDENT", "GLOBAL", null);
    private final CurrentUser admin = user(1L, "admin01", "SUPER_ADMIN", "GLOBAL", null);

    @BeforeEach
    void setUp() {
        store = mock(M1Store.class);
        roomService = mock(RoomService.class);
        seatService = mock(SeatService.class);
        accounts = mock(AccountDirectory.class);
        service = new M1ReservationService(store, roomService, seatService, accounts, Optional.empty(), 4, fixedClock);

        when(accounts.find(101L)).thenReturn(new AccountDirectory.Account(101L, "林知夏", "s@campus.edu.cn", 1L));
        when(roomService.getInternalRoomSnapshot(10L)).thenReturn(sampleRoom(10L, null, ResourceStatus.NORMAL));
        when(seatService.getInternalSeatSnapshot(100L)).thenReturn(sampleSeat(100L, 10L, ResourceStatus.NORMAL));
    }

    @Test
    void createReservationSucceedsAndWritesConstraint() {
        var req = new CreateReservationRequest(10L, 100L, today, "09:00", "12:00", "req-001");
        when(store.findActiveRestrictions(eq(101L), any())).thenReturn(List.of());
        when(store.lockOverlappingConstraints(eq(10L), eq(100L), any(), any())).thenReturn(List.of());
        when(store.lockOverlappingStudentReservations(eq(101L), any(), any())).thenReturn(List.of());
        when(store.insertReservation(eq("req-001"), eq(101L), eq(10L), eq(100L), any(), any())).thenReturn(55L);
        when(store.findReservationById(55L, false)).thenReturn(sampleRow(55L, 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(9, 0)), LocalDateTime.of(today, LocalTime.of(12, 0)), "PENDING_CHECKIN"));

        ReservationDTO dto = service.create(student, req);

        var order = inOrder(accounts, store, roomService, seatService);
        order.verify(accounts).lockForReservation(101L);
        order.verify(store).findReservationByRequestKey("req-001");
        order.verify(roomService).lockForReservation(10L);
        order.verify(seatService).getInternalSeatSnapshot(100L);
        assertEquals(55L, dto.id());
        assertEquals("PENDING_CHECKIN", dto.status());
        assertEquals("09:00", dto.start());
        assertEquals("12:00", dto.end());
        verify(store).insertSeatConstraint(eq(10L), eq(100L), eq("M1"), eq("55"), any(), any());
    }

    @Test
    void createReservationRejectsMoreThanFourHoursOrOutsideThreeDays() {
        var tooLong = new CreateReservationRequest(10L, 100L, today, "09:00", "14:00", "req-long");
        ApiException ex1 = assertThrows(ApiException.class, () -> service.create(student, tooLong));
        assertEquals("VALIDATION_ERROR", ex1.getCode());

        var tooFar = new CreateReservationRequest(10L, 100L, today.plusDays(3), "09:00", "11:00", "req-far");
        ApiException ex2 = assertThrows(ApiException.class, () -> service.create(student, tooFar));
        assertEquals("VALIDATION_ERROR", ex2.getCode());
    }

    @Test
    void createReservationRejectsWhenRestrictedOrUnderMaintenance() {
        var req = new CreateReservationRequest(10L, 100L, today, "09:00", "11:00", "req-block");
        when(store.findActiveRestrictions(eq(101L), any())).thenReturn(List.of(
                new RestrictionRow(1L, 101L, "WEEKLY_CANCEL", today, 5L,
                        LocalDateTime.of(today, LocalTime.of(7, 0)),
                        LocalDateTime.of(today.plusDays(1), LocalTime.of(7, 0)), "ACTIVE")));

        ApiException restricted = assertThrows(ApiException.class, () -> service.create(student, req));
        assertEquals("BOOKING_RESTRICTED", restricted.getCode());

        when(store.findActiveRestrictions(eq(101L), any())).thenReturn(List.of());
        when(store.lockOverlappingConstraints(eq(10L), eq(100L), any(), any())).thenReturn(List.of(
                new ConstraintRow(9L, 10L, null, "M3", "88", 1L,
                        LocalDateTime.of(today, LocalTime.of(7, 0)), null, "ACTIVE")));
        ApiException maint = assertThrows(ApiException.class, () -> service.create(student, req));
        assertEquals("ROOM_UNDER_MAINTENANCE", maint.getCode());
    }

    @Test
    void createReservationRejectsOtherDepartmentStudent() {
        when(roomService.getInternalRoomSnapshot(10L)).thenReturn(sampleRoom(10L, 2L, ResourceStatus.NORMAL));
        when(store.findActiveRestrictions(eq(101L), any())).thenReturn(List.of());
        var req = new CreateReservationRequest(10L, 100L, today, "09:00", "11:00", "req-dept");

        ApiException ex = assertThrows(ApiException.class, () -> service.create(student, req));
        assertEquals("AUTH_FORBIDDEN", ex.getCode());
    }

    @Test
    void createReservationIsIdempotentByRequestKey() {
        ReservationRow existing = sampleRow(77L, 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(9, 0)), LocalDateTime.of(today, LocalTime.of(11, 0)), "PENDING_CHECKIN");
        when(store.findReservationByRequestKey("dup-key")).thenReturn(existing);

        ReservationDTO dto = service.create(student, new CreateReservationRequest(10L, 100L, today, "09:00", "11:00", "dup-key"));
        assertEquals(77L, dto.id());
        verify(roomService, never()).lockForReservation(anyLong());
        verify(store, never()).insertReservation(any(), anyLong(), anyLong(), anyLong(), any(), any());
    }

    @Test
    void studentCancelTriggers24HourRestrictionOnThirdWeeklyCancel() {
        ReservationRow row = sampleRow(12L, 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(10, 0)), LocalDateTime.of(today, LocalTime.of(12, 0)), "PENDING_CHECKIN");
        ReservationRow cancelled = new ReservationRow(12L, "k", 101L, 10L, 100L,
                row.startTime(), row.endTime(), "CANCELLED", null, "STUDENT_CANCEL", "临时有事",
                LocalDateTime.of(today, LocalTime.of(8, 0)), 101L, row.createdAt());
        when(store.findReservationById(12L, true)).thenReturn(row);
        when(store.findReservationById(12L, false)).thenReturn(cancelled);
        when(store.countWeeklyStudentCancels(eq(101L), any(), any())).thenReturn(3);

        ReservationDTO result = service.cancelByStudent(student, 12L, new CancelReservationRequest("临时有事"));
        assertEquals("CANCELLED", result.status());
        verify(store).releaseConstraint(eq("M1"), eq("12"), any(), eq("STUDENT_CANCEL"));
        verify(store).upsertRestriction(eq(101L), eq("WEEKLY_CANCEL"), eq(LocalDate.of(2026, 12, 21)), eq(12L), any(), any());
    }

    @Test
    void studentCancelRejectedWithin15MinutesOfStart() {
        ReservationRow row = sampleRow(13L, 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(8, 10)), LocalDateTime.of(today, LocalTime.of(10, 10)), "PENDING_CHECKIN");
        when(store.findReservationById(13L, true)).thenReturn(row);

        ApiException ex = assertThrows(ApiException.class,
                () -> service.cancelByStudent(student, 13L, new CancelReservationRequest("来不及")));
        assertEquals("CANCEL_DEADLINE_PASSED", ex.getCode());
    }

    @Test
    void adminCancelDoesNotTriggerStudentRestriction() {
        ReservationRow row = sampleRow(14L, 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(10, 0)), LocalDateTime.of(today, LocalTime.of(12, 0)), "PENDING_CHECKIN");
        ReservationRow cancelled = new ReservationRow(14L, "k", 101L, 10L, 100L,
                row.startTime(), row.endTime(), "CANCELLED", null, "ADMIN_CANCEL", "临时检修",
                LocalDateTime.of(today, LocalTime.of(8, 0)), 1L, row.createdAt());
        when(store.findReservationById(14L, true)).thenReturn(row);
        when(store.findReservationById(14L, false)).thenReturn(cancelled);

        ReservationDTO result = service.cancelByAdmin(admin, 14L, new AdminCancelRequest("临时检修"));
        assertEquals("CANCELLED", result.status());
        verify(store, never()).upsertRestriction(anyLong(), any(), any(), anyLong(), any(), any());
    }

    @Test
    void listOccupiedSeatsSeparatesSeatBlocksAndWholeRoomBlocks() {
        when(store.findActiveConstraintsInRange(any(), any(), isNull())).thenReturn(List.of(
                new ConstraintRow(1L, 10L, 100L, "M1", "55", 1L,
                        LocalDateTime.of(today, LocalTime.of(9, 0)), LocalDateTime.of(today, LocalTime.of(11, 0)), "ACTIVE"),
                new ConstraintRow(2L, 20L, null, "M3", "99", 1L,
                        LocalDateTime.of(today, LocalTime.of(7, 0)), null, "ACTIVE")));

        OccupiedSeatsResponse resp = service.listOccupiedSeats(today, "09:00", "11:00", null);
        assertEquals(1, resp.items().size());
        assertEquals(100L, resp.items().get(0).seatId());
        assertEquals(List.of(20L), resp.blockedRoomIds());
    }

    @Test
    void emptyDepartmentMustNotFallBackToGlobalReservations() {
        var scoped = user(203, "dept", "CLASSROOM_ADMIN", "DEPARTMENT", 1L);
        service.list(scoped, ViewMode.ADMIN, null, null, null, null, null, 1, 20);
        verify(store).countReservations(null, java.util.Set.of(), null, null, null, null, null);
    }

    private static CurrentUser user(long id, String username, String roleCode, String scopeType, Long refId) {
        RoleAssignment r = new RoleAssignment();
        r.setUserId(id);
        r.setRoleCode(roleCode);
        r.setScopeType(scopeType);
        r.setScopeRefId(refId);
        return new CurrentUser(id, username, List.of(r));
    }

    private static RoomDetailDTO sampleRoom(long id, Long deptId, ResourceStatus status) {
        OffsetDateTime ts = OffsetDateTime.of(2026, 12, 1, 8, 0, 0, 0, BEIJING);
        var slot = new OpeningTimeDTO(1L, id, 4, LocalTime.of(8, 0), LocalTime.of(22, 0), true, ts, ts);
        return new RoomDetailDTO(id, "HD-A101", "第一教学楼 A101", "邯郸校区", "第一教学楼", 1,
                RoomType.CLASSROOM, deptId, deptId == null ? null : "院系", 60, status, null,
                ts, ts, new SeatSummaryDTO(60, 60, 0, 0), List.of(slot));
    }

    private static SeatDetailDTO sampleSeat(long id, long roomId, ResourceStatus status) {
        OffsetDateTime ts = OffsetDateTime.of(2026, 12, 1, 8, 0, 0, 0, BEIJING);
        return new SeatDetailDTO(id, roomId, "001", true, false, status, null, ts, ts,
                "HD-A101", "第一教学楼 A101", ResourceStatus.NORMAL, null);
    }

    private static ReservationRow sampleRow(
            long id, long studentId, long roomId, long seatId,
            LocalDateTime start, LocalDateTime end, String status) {
        return new ReservationRow(id, "req-" + id, studentId, roomId, seatId, start, end,
                status, null, null, null, null, null, start.minusHours(1));
    }
}
