package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.service.RoomService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class M1CheckinAndStatsService {

    private final M1Store store;
    private final M1ReservationService reservationService;
    private final RoomService roomService;
    private final AccountDirectory accounts;
    private final Optional<NotifyService> notifyService;
    private final SecureRandom random;
    private final Clock clock;

    @Autowired
    public M1CheckinAndStatsService(
            M1Store store,
            M1ReservationService reservationService,
            RoomService roomService,
            AccountDirectory accounts,
            Optional<NotifyService> notifyService) {
        this(store, reservationService, roomService, accounts, notifyService, new SecureRandom(), Clock.system(BEIJING));
    }

    M1CheckinAndStatsService(
            M1Store store,
            M1ReservationService reservationService,
            RoomService roomService,
            AccountDirectory accounts,
            Optional<NotifyService> notifyService,
            SecureRandom random,
            Clock clock) {
        this.store = store;
        this.reservationService = reservationService;
        this.roomService = roomService;
        this.accounts = accounts;
        this.notifyService = notifyService;
        this.random = random;
        this.clock = clock;
    }

    @Transactional
    public RoomCheckinCodeDTO getRoomCheckinCode(CurrentUser user, long roomId) {
        var scope = M1Access.requireAdminScope(user);
        RoomDetailDTO room = roomService.getInternalRoomSnapshot(roomId);
        if (!scope.allowsRoom(roomId, room.departmentId())) {
            throw ApiException.forbidden();
        }
        LocalDateTime validFrom = now().truncatedTo(ChronoUnit.HOURS);
        String candidate = String.format("%06d", random.nextInt(1_000_000));
        String code = store.getOrCreateCheckinCode(roomId, validFrom, candidate);
        return new RoomCheckinCodeDTO(roomId, room.roomName(), code, toOffset(validFrom), toOffset(validFrom.plusHours(1)));
    }

    @Transactional
    public ReservationDTO checkin(CurrentUser user, long reservationId, CheckinRequest request) {
        M1Access.requireStudent(user);
        ReservationRow row = store.findReservationById(reservationId, true);
        if (row == null) {
            throw ApiException.notFound("RESERVATION_NOT_FOUND", "预约记录不存在");
        }
        if (row.studentId() != user.id()) {
            throw ApiException.forbidden();
        }
        // M1-007: 已签到预约重复提交幂等返回，不覆盖首次签到时间
        if ("CHECKED_IN".equals(row.status())) {
            return reservationService.toDto(row);
        }
        if (!"PENDING_CHECKIN".equals(row.status())) {
            throw ApiException.conflict("RESERVATION_NOT_CHECKINABLE", "该预约当前状态不可签到");
        }
        LocalDateTime now = now();
        LocalDateTime openAt = row.startTime().minusMinutes(15);
        LocalDateTime closeAt = row.startTime().plusMinutes(15);
        if (now.isBefore(openAt)) {
            throw ApiException.conflict("CHECKIN_TOO_EARLY", "尚未到达签到时间（允许提前 15 分钟签到）");
        }
        if (!now.isBefore(closeAt)) {
            throw ApiException.conflict("CHECKIN_EXPIRED", "已超过预约开始后 15 分钟，无法签到");
        }
        LocalDateTime hourSlot = now.truncatedTo(ChronoUnit.HOURS);
        String candidate = String.format("%06d", random.nextInt(1_000_000));
        String validCode = store.getOrCreateCheckinCode(row.roomId(), hourSlot, candidate);
        if (validCode == null || !validCode.equals(request.code())) {
            throw ApiException.conflict("CHECKIN_CODE_INVALID", "签到码错误或已过期");
        }
        store.markCheckedIn(reservationId, now);
        return reservationService.toDto(store.findReservationById(reservationId, false));
    }

    public ReservationCreditDTO getCredit(CurrentUser user, Long targetUserId) {
        long uid = targetUserId == null ? user.id() : targetUserId;
        if (uid != user.id() && !M1Access.isAdmin(user)) {
            throw ApiException.forbidden();
        }
        LocalDateTime now = now();
        LocalDate today = now.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate monthStart = today.withDayOfMonth(1);

        int weeklyCancels = store.countWeeklyStudentCancels(
                uid, monday.atStartOfDay(), monday.plusWeeks(1).atStartOfDay());
        int monthlyNoShows = store.countMonthlyValidViolations(
                uid, monthStart.atStartOfDay(), monthStart.plusMonths(1).atStartOfDay());
        List<RestrictionRow> active = store.findActiveRestrictions(uid, now);
        boolean restricted = !active.isEmpty();
        RestrictionRow latest = restricted ? active.get(0) : null;
        String reason = latest == null ? null : ("WEEKLY_CANCEL".equals(latest.restrictionType())
                ? "自然周主动取消达到 3 次，暂停新预约 24 小时"
                : "自然月有效未签到违约达到 3 次，暂停新预约 7 天");
        int score = Math.max(0, 100 - monthlyNoShows * 15 - (weeklyCancels >= 3 ? 10 : 0));
        return new ReservationCreditDTO(
                uid, score, weeklyCancels, monthlyNoShows, restricted,
                reason, latest == null ? null : toOffset(latest.endTime()));
    }

    public ReservationStatsResponse getStats(CurrentUser user, LocalDate dateFrom, LocalDate dateTo, Long roomId) {
        if (dateTo.isBefore(dateFrom)) {
            throw ApiException.validation("dateTo", "结束日期不能早于开始日期");
        }
        var scope = M1Access.requireAdminScope(user);
        Set<Long> allowedRooms = null;
        if (!scope.global()) {
            allowedRooms = scope.roomIds();
            if (roomId != null) {
                RoomDetailDTO room = safeRoom(roomId);
                if (room == null || !scope.allowsRoom(roomId, room.departmentId())) {
                    throw ApiException.forbidden();
                }
                allowedRooms = Set.of(roomId);
            }
        }
        List<RoomStatRow> rows = store.aggregateRoomStats(
                dateFrom.atStartOfDay(), dateTo.plusDays(1).atStartOfDay(), allowedRooms, roomId);
        List<RoomStatItem> items = new ArrayList<>(rows.size());
        for (RoomStatRow row : rows) {
            RoomDetailDTO room = safeRoom(row.roomId());
            String name = room == null ? ("自习室 #" + row.roomId()) : room.roomName();
            int rate = row.total() <= 0 ? 0 : (int) Math.round((row.checkedIn() * 100.0) / row.total());
            items.add(new RoomStatItem(row.roomId(), name, row.total(), row.checkedIn(), row.cancelled(), row.noShow(), rate));
        }
        return new ReservationStatsResponse(dateFrom.toString(), dateTo.toString(), items);
    }

    public PageResponse<ViolationDTO> listViolations(
            CurrentUser user, ViewMode viewMode, Long studentId, String status, int page, int size) {
        Long filterStudent = viewMode == ViewMode.ADMIN ? studentId : user.id();
        if (viewMode == ViewMode.ADMIN) {
            M1Access.requireAdminScope(user);
        }
        List<ViolationRow> rows = store.queryViolations(filterStudent, status, page, size);
        long total = store.countViolations(filterStudent, status);
        Map<Long, String> names = new HashMap<>();
        List<ViolationDTO> items = rows.stream().map(v -> toViolationDto(v, names)).toList();
        return new PageResponse<>(items, page, size, total);
    }

    @Transactional
    public ViolationDTO correctViolation(CurrentUser user, long violationId, CorrectViolationRequest request) {
        M1Access.requireSuperAdmin(user);
        String reason = request == null || request.reason() == null ? "" : request.reason().trim();
        if (reason.isBlank()) {
            throw ApiException.validation("reason", "更正原因不能为空");
        }
        ViolationRow row = store.findViolationById(violationId, true);
        if (row == null) {
            throw ApiException.notFound("VIOLATION_NOT_FOUND", "违约记录不存在");
        }
        if (!"VALID".equals(row.status())) {
            throw ApiException.conflict("VIOLATION_ALREADY_REVOKED", "该违约记录已撤销");
        }
        LocalDateTime now = now();
        store.revokeViolation(violationId, user.id(), now, reason);

        // 若该自然月有效违约数降至 3 次以下，同步撤销该月 MONTHLY_NO_SHOW 暂停限制
        LocalDate monthStart = row.occurredAt().toLocalDate().withDayOfMonth(1);
        int remaining = store.countMonthlyValidViolations(
                row.studentId(), monthStart.atStartOfDay(), monthStart.plusMonths(1).atStartOfDay());
        if (remaining < 3) {
            store.revokeMonthlyRestriction(row.studentId(), monthStart, user.id(), now, "违约误记更正：" + reason);
        }

        if (notifyService.isPresent()) {
            ReservationRow res = store.findReservationById(row.reservationId(), false);
            if (res != null) {
                RoomDetailDTO room = safeRoom(res.roomId());
                notifyService.get().append(new NotifyContracts.Audit(
                        "m1-correct-violation:" + violationId + ":" + user.id(),
                        NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                        Long.toString(row.reservationId()), res.roomId(),
                        room == null ? null : room.departmentId(), user.id(),
                        "CORRECT_VIOLATION", "VALID", "REVOKED", reason,
                        NotifyContracts.Result.SUCCESS, toOffset(now)));
            }
        }
        return toViolationDto(store.findViolationById(violationId, false), new HashMap<>());
    }

    private ViolationDTO toViolationDto(ViolationRow v, Map<Long, String> names) {
        String studentName = names.computeIfAbsent(v.studentId(), id -> {
            var acc = accounts.find(id);
            return acc == null ? null : acc.name();
        });
        return new ViolationDTO(
                v.id(), v.reservationId(), v.studentId(), studentName, v.violationType(),
                toOffset(v.occurredAt()), v.status(), v.correctedBy(),
                toOffset(v.correctedAt()), v.correctionReason(), toOffset(v.createdAt()));
    }

    private RoomDetailDTO safeRoom(long roomId) {
        try {
            return roomService.getInternalRoomSnapshot(roomId);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }
}
