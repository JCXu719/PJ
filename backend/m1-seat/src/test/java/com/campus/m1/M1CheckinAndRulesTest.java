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
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.dto.SeatSummaryDTO;
import com.campus.d.space.service.RoomService;
import java.security.SecureRandom;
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

class M1CheckinAndRulesTest {

    private M1Store store;
    private M1ReservationService reservationService;
    private RoomService roomService;
    private AccountDirectory accounts;
    private M1CheckinAndStatsService service;

    // 2026-12-24 09:05:00 +08:00
    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-24T01:05:00Z"), BEIJING);
    private final LocalDate today = LocalDate.of(2026, 12, 24);
    private final CurrentUser student = user(101L, "student01", "STUDENT", "GLOBAL", null);
    private final CurrentUser superAdmin = user(1L, "admin01", "SUPER_ADMIN", "GLOBAL", null);

    @BeforeEach
    void setUp() {
        store = mock(M1Store.class);
        reservationService = mock(M1ReservationService.class);
        roomService = mock(RoomService.class);
        accounts = mock(AccountDirectory.class);
        SecureRandom fixedRandom = new SecureRandom() {
            @Override
            public int nextInt(int bound) {
                return 4291; // formats as "004291" (preserves leading zeros)
            }
        };
        service = new M1CheckinAndStatsService(
                store, reservationService, roomService, accounts, Optional.empty(), fixedRandom, fixedClock);
        OffsetDateTime ts = OffsetDateTime.of(2026, 12, 1, 8, 0, 0, 0, BEIJING);
        when(roomService.getInternalRoomSnapshot(10L)).thenReturn(
                new RoomDetailDTO(10L, "HD-A101", "第一教学楼 A101", "邯郸校区", "第一教学楼", 1,
                        RoomType.CLASSROOM, null, null, 60, ResourceStatus.NORMAL, null,
                        ts, ts, new SeatSummaryDTO(60, 60, 0, 0), List.of()));
    }

    @Test
    void roomCheckinCodePreservesLeadingZerosAndBlocksStudents() {
        when(store.getOrCreateCheckinCode(eq(10L), eq(LocalDateTime.of(today, LocalTime.of(9, 0))), eq("004291")))
                .thenReturn("004291");

        RoomCheckinCodeDTO dto = service.getRoomCheckinCode(superAdmin, 10L);
        assertEquals("004291", dto.code());
        assertEquals(6, dto.code().length());

        ApiException forbidden = assertThrows(ApiException.class, () -> service.getRoomCheckinCode(student, 10L));
        assertEquals("AUTH_FORBIDDEN", forbidden.getCode());
    }

    @Test
    void checkinSucceedsWithinWindowAndRejectsWrongCodeOrExpired() {
        ReservationRow pending = new ReservationRow(50L, "k", 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(9, 0)), LocalDateTime.of(today, LocalTime.of(12, 0)),
                "PENDING_CHECKIN", null, null, null, null, null, LocalDateTime.of(today, LocalTime.of(8, 0)));
        ReservationRow checked = new ReservationRow(50L, "k", 101L, 10L, 100L,
                pending.startTime(), pending.endTime(), "CHECKED_IN", LocalDateTime.of(today, LocalTime.of(9, 5)),
                null, null, null, null, pending.createdAt());

        when(store.findReservationById(50L, true)).thenReturn(pending);
        when(store.findReservationById(50L, false)).thenReturn(checked);
        when(store.getOrCreateCheckinCode(eq(10L), eq(LocalDateTime.of(today, LocalTime.of(9, 0))), anyString()))
                .thenReturn("004291");
        when(reservationService.toDto(checked)).thenReturn(new ReservationDTO(
                50L, "RES-20261224-050", "k", 101L, "林知夏", 10L, "第一教学楼 A101", "第一教学楼", 100L, "001",
                "2026-12-24", "09:00", "12:00", toOffset(pending.startTime()), toOffset(pending.endTime()),
                "CHECKED_IN", "CHECKED_IN", toOffset(checked.checkedInAt()), null, null, null, toOffset(pending.createdAt())));

        ApiException wrong = assertThrows(ApiException.class,
                () -> service.checkin(student, 50L, new CheckinRequest("999999")));
        assertEquals("CHECKIN_CODE_INVALID", wrong.getCode());

        ReservationDTO ok = service.checkin(student, 50L, new CheckinRequest("004291"));
        assertEquals("CHECKED_IN", ok.status());
        verify(store).markCheckedIn(eq(50L), eq(LocalDateTime.of(today, LocalTime.of(9, 5))));

        // M1-007: the exact deadline is inclusive, the next second is too late.
        ReservationRow boundary = new ReservationRow(51L, "k2", 101L, 10L, 100L,
                today.atTime(8, 50), today.atTime(10, 50), "PENDING_CHECKIN",
                null, null, null, null, null, pending.createdAt());
        when(store.findReservationById(51L, true)).thenReturn(boundary);
        service.checkin(student, 51L, new CheckinRequest("004291"));
        verify(store).markCheckedIn(51L, today.atTime(9, 5));

        ReservationRow expired = new ReservationRow(51L, "k2", 101L, 10L, 100L,
                LocalDateTime.of(today, LocalTime.of(8, 49, 59)), LocalDateTime.of(today, LocalTime.of(10, 50)),
                "PENDING_CHECKIN", null, null, null, null, null, LocalDateTime.of(today, LocalTime.of(7, 0)));
        when(store.findReservationById(51L, true)).thenReturn(expired);
        ApiException exp = assertThrows(ApiException.class,
                () -> service.checkin(student, 51L, new CheckinRequest("004291")));
        assertEquals("CHECKIN_EXPIRED", exp.getCode());
    }

    @Test
    void statsComputesCheckinRateSafelyAndBlocksStudents() {
        when(store.aggregateRoomStats(any(), any(), isNull(), isNull())).thenReturn(List.of(
                new RoomStatRow(10L, 4L, 3L, 1L, 0L)));

        ReservationStatsResponse resp = service.getStats(superAdmin, today.minusDays(6), today, null);
        assertEquals(1, resp.items().size());
        assertEquals(75, resp.items().get(0).checkinRate());
        assertEquals("第一教学楼 A101", resp.items().get(0).roomName());

        assertThrows(ApiException.class, () -> service.getStats(student, today.minusDays(6), today, null));
    }

    @Test
    void correctViolationRevokesMonthlyRestrictionWhenBelowThree() {
        String reason = "核".repeat(255);
        ViolationRow valid = new ViolationRow(8L, 50L, 101L, "NO_SHOW",
                LocalDateTime.of(today, LocalTime.of(9, 15)), "VALID", null, null, null,
                LocalDateTime.of(today, LocalTime.of(9, 15)));
        ViolationRow revoked = new ViolationRow(8L, 50L, 101L, "NO_SHOW",
                valid.occurredAt(), "REVOKED", 1L, LocalDateTime.of(today, LocalTime.of(9, 5)), reason, valid.createdAt());
        when(store.findViolationById(8L, true)).thenReturn(valid);
        when(store.findViolationById(8L, false)).thenReturn(revoked);
        when(store.countMonthlyValidViolations(eq(101L), any(), any())).thenReturn(2);

        ViolationDTO dto = service.correctViolation(superAdmin, 8L, new CorrectViolationRequest(reason));
        assertEquals("REVOKED", dto.status());
        verify(store).revokeMonthlyRestriction(eq(101L), eq(LocalDate.of(2026, 12, 1)), eq(1L), any(), eq(reason));
    }

    @Test
    void roomScopeRestrictsBothViolationRowsAndCount() {
        var admin = user(104, "room", "CLASSROOM_ADMIN", "ROOM", 10L);
        service.listViolations(admin, ViewMode.ADMIN, 101L, "VALID", 2, 10);
        verify(store).queryViolations(101L, "VALID", java.util.Set.of(10L), 2, 10);
        verify(store).countViolations(101L, "VALID", java.util.Set.of(10L));
    }

    @Test
    void departmentExpansionAlsoAppliesToStats() {
        var admin = user(203, "dept", "CLASSROOM_ADMIN", "DEPARTMENT", 1L);
        var ids = java.util.Set.of(10L, 11L);
        when(roomService.getInternalRoomIdsForDepartments(java.util.Set.of(1L))).thenReturn(ids);
        service.listViolations(admin, ViewMode.ADMIN, null, null, 1, 20);
        verify(store).countViolations(null, null, ids);
        service.getStats(admin, today, today, null);
        verify(store).aggregateRoomStats(any(), any(), eq(ids), isNull());
    }

    @Test
    void studentScopeUsesAuthenticatedUserAndCannotSwitchToAdmin() {
        service.listViolations(student, ViewMode.SELF, 999L, null, 1, 10);
        verify(store).queryViolations(101L, null, null, 1, 10);
        assertThrows(ApiException.class, () -> service.listViolations(student, ViewMode.ADMIN, null, null, 1, 10));
    }

    @Test
    void statsRejectsRoomsOutsideScopeBeforeQuery() {
        var admin = user(104, "room", "CLASSROOM_ADMIN", "ROOM", 10L);
        assertThrows(ApiException.class, () -> service.getStats(admin, today, today, 11L));
        verifyNoInteractions(store);
    }

    @Test
    void correctionRequiresSuperAdminAndNonBlankReason() {
        var request = new CorrectViolationRequest("核实签到故障");
        for (var actor : List.of(student, user(104, "room", "CLASSROOM_ADMIN", "ROOM", 10L),
                user(105, "ops", "OPERATION_ADMIN", "GLOBAL", null))) {
            assertThrows(ApiException.class, () -> service.correctViolation(actor, 8L, request));
        }
        assertThrows(ApiException.class, () -> service.correctViolation(superAdmin, 8L,
                new CorrectViolationRequest("   ")));
        verifyNoInteractions(store);
    }

    @Test
    void correctionKeepsRestrictionWhenThreeRemainAndRejectsRepeat() {
        var time = today.atTime(9, 15);
        var request = new CorrectViolationRequest("核实签到故障");
        var valid = new ViolationRow(8L, 50L, 101L, "NO_SHOW", time, "VALID", null, null, null, time);
        var revoked = new ViolationRow(8L, 50L, 101L, "NO_SHOW", time, "REVOKED", 1L, time, request.reason(), time);
        when(store.findViolationById(8L, true)).thenReturn(valid, revoked);
        when(store.findViolationById(8L, false)).thenReturn(revoked);
        when(store.countMonthlyValidViolations(eq(101L), any(), any())).thenReturn(3);
        service.correctViolation(superAdmin, 8L, request);
        var ex = assertThrows(ApiException.class, () -> service.correctViolation(superAdmin, 8L, request));
        assertEquals("VIOLATION_ALREADY_REVOKED", ex.getCode());
        verify(store, times(1)).revokeViolation(eq(8L), eq(1L), any(), eq(request.reason()));
        verify(store, never()).revokeMonthlyRestriction(anyLong(), any(), anyLong(), any(), any());
    }

    private static CurrentUser user(long id, String username, String roleCode, String scopeType, Long refId) {
        RoleAssignment r = new RoleAssignment();
        r.setUserId(id);
        r.setRoleCode(roleCode);
        r.setScopeType(scopeType);
        r.setScopeRefId(refId);
        return new CurrentUser(id, username, List.of(r));
    }
}
