package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class M1Controller {

    private final M1ReservationService reservationService;
    private final M1CheckinAndStatsService checkinAndStatsService;

    public M1Controller(
            M1ReservationService reservationService,
            M1CheckinAndStatsService checkinAndStatsService) {
        this.reservationService = reservationService;
        this.checkinAndStatsService = checkinAndStatsService;
    }

    @GetMapping("/reservations")
    public PageResponse<ReservationDTO> listReservations(
            @RequestParam(defaultValue = "SELF") ViewMode viewMode,
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        checkPage(page, size);
        if (roomId != null && roomId < 1) {
            throw ApiException.validation("roomId", "空间 ID 必须大于 0");
        }
        return reservationService.list(CurrentUser.get(), viewMode, roomId, status, date, dateFrom, dateTo, page, size);
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationDTO createReservation(@Valid @RequestBody CreateReservationRequest request) {
        return reservationService.create(CurrentUser.get(), request);
    }

    @GetMapping("/reservations/occupied-seats")
    public OccupiedSeatsResponse listOccupiedSeats(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam String start,
            @RequestParam String end,
            @RequestParam(required = false) Long roomId) {
        if (roomId != null && roomId < 1) {
            throw ApiException.validation("roomId", "空间 ID 必须大于 0");
        }
        return reservationService.listOccupiedSeats(date, start, end, roomId);
    }

    @PostMapping("/reservations/{reservationId}/cancel")
    public ReservationDTO cancelReservation(
            @PathVariable Long reservationId,
            @Valid @RequestBody(required = false) CancelReservationRequest request) {
        checkId("reservationId", reservationId);
        return reservationService.cancelByStudent(CurrentUser.get(), reservationId, request);
    }

    @PostMapping("/reservations/{reservationId}/admin-cancel")
    public ReservationDTO adminCancelReservation(
            @PathVariable Long reservationId,
            @Valid @RequestBody AdminCancelRequest request) {
        checkId("reservationId", reservationId);
        return reservationService.cancelByAdmin(CurrentUser.get(), reservationId, request);
    }

    @PostMapping("/reservations/{reservationId}/checkin")
    public ReservationDTO checkinReservation(
            @PathVariable Long reservationId,
            @Valid @RequestBody CheckinRequest request) {
        checkId("reservationId", reservationId);
        return checkinAndStatsService.checkin(CurrentUser.get(), reservationId, request);
    }

    @GetMapping("/rooms/{roomId}/checkin-code")
    public RoomCheckinCodeDTO getRoomCheckinCode(@PathVariable Long roomId) {
        checkId("roomId", roomId);
        return checkinAndStatsService.getRoomCheckinCode(CurrentUser.get(), roomId);
    }

    @GetMapping("/reservations/credit")
    public ReservationCreditDTO getCredit(@RequestParam(required = false) Long userId) {
        if (userId != null && userId < 1) {
            throw ApiException.validation("userId", "用户 ID 必须大于 0");
        }
        return checkinAndStatsService.getCredit(CurrentUser.get(), userId);
    }

    @GetMapping("/reservations/stats")
    public ReservationStatsResponse getStats(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) Long roomId) {
        if (roomId != null && roomId < 1) {
            throw ApiException.validation("roomId", "空间 ID 必须大于 0");
        }
        return checkinAndStatsService.getStats(CurrentUser.get(), dateFrom, dateTo, roomId);
    }

    @GetMapping("/violations")
    public PageResponse<ViolationDTO> listViolations(
            @RequestParam(defaultValue = "SELF") ViewMode viewMode,
            @RequestParam(required = false) Long studentId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        checkPage(page, size);
        return checkinAndStatsService.listViolations(CurrentUser.get(), viewMode, studentId, status, page, size);
    }

    @PatchMapping("/violations/{violationId}/correct")
    public ViolationDTO correctViolation(
            @PathVariable Long violationId,
            @Valid @RequestBody CorrectViolationRequest request) {
        checkId("violationId", violationId);
        return checkinAndStatsService.correctViolation(CurrentUser.get(), violationId, request);
    }

    private static void checkId(String field, Long id) {
        if (id == null || id < 1) {
            throw ApiException.validation(field, "资源 ID 必须大于 0");
        }
    }

    private static void checkPage(int page, int size) {
        if (page < 1) {
            throw ApiException.validation("page", "页码必须大于 0");
        }
        if (size < 1 || size > 100) {
            throw ApiException.validation("size", "每页数量必须在 1-100 之间");
        }
    }
}
