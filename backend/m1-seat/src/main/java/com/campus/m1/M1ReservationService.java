package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.dto.OpeningTimeDTO;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.dto.SeatDetailDTO;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class M1ReservationService {

    private static final DateTimeFormatter CODE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DISPLAY_DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final M1Store store;
    private final RoomService roomService;
    private final SeatService seatService;
    private final AccountDirectory accounts;
    private final Optional<NotifyService> notifyService;
    private final int maxBookingHours;
    private final Clock clock;

    @Autowired
    public M1ReservationService(
            M1Store store,
            RoomService roomService,
            SeatService seatService,
            AccountDirectory accounts,
            Optional<NotifyService> notifyService,
            @Value("${m1.reservation.max-hours:4}") int maxBookingHours) {
        this(store, roomService, seatService, accounts, notifyService, maxBookingHours, Clock.system(BEIJING));
    }

    M1ReservationService(
            M1Store store,
            RoomService roomService,
            SeatService seatService,
            AccountDirectory accounts,
            Optional<NotifyService> notifyService,
            int maxBookingHours,
            Clock clock) {
        this.store = store;
        this.roomService = roomService;
        this.seatService = seatService;
        this.accounts = accounts;
        this.notifyService = notifyService;
        this.maxBookingHours = maxBookingHours;
        this.clock = clock;
    }

    public PageResponse<ReservationDTO> list(
            CurrentUser user, ViewMode viewMode, Long roomId, String status,
            LocalDate date, LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        if (dateFrom != null && dateTo != null && dateTo.isBefore(dateFrom)) {
            throw ApiException.validation("dateTo", "结束日期不能早于开始日期");
        }
        Long studentFilter = null;
        Set<Long> allowedRooms = null;
        if (viewMode == ViewMode.ADMIN) {
            var scope = M1Access.requireAdminScope(user);
            allowedRooms = scope.allowedRoomIds(roomService);
            if (roomId != null && allowedRooms != null && !allowedRooms.contains(roomId)) {
                throw ApiException.forbidden();
            }
        } else {
            studentFilter = user.id();
        }
        List<ReservationRow> rows = store.queryReservations(
                studentFilter, allowedRooms, roomId, status, date, dateFrom, dateTo, page, size);
        long total = store.countReservations(studentFilter, allowedRooms, roomId, status, date, dateFrom, dateTo);
        return new PageResponse<>(toDtos(rows), page, size, total);
    }

    public OccupiedSeatsResponse listOccupiedSeats(LocalDate date, String start, String end, Long roomId) {
        LocalTime startTime = parseWholeHour("start", start);
        LocalTime endTime = parseWholeHour("end", end);
        if (!endTime.isAfter(startTime)) {
            throw ApiException.validation("end", "结束时间必须晚于开始时间");
        }
        LocalDateTime startAt = LocalDateTime.of(date, startTime);
        LocalDateTime endAt = LocalDateTime.of(date, endTime);
        List<ConstraintRow> active = store.findActiveConstraintsInRange(startAt, endAt, roomId);
        List<OccupiedSeatItem> items = new ArrayList<>();
        Set<Long> blockedRooms = new LinkedHashSet<>();
        for (ConstraintRow row : active) {
            if (row.seatId() != null) {
                items.add(new OccupiedSeatItem(row.roomId(), row.seatId(), row.sourceModule()));
            } else {
                blockedRooms.add(row.roomId());
            }
        }
        return new OccupiedSeatsResponse(items, List.copyOf(blockedRooms));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationDTO create(CurrentUser user, CreateReservationRequest request) {
        M1Access.requireStudent(user);
        String requestKey = (request.requestKey() == null || request.requestKey().isBlank())
                ? UUID.randomUUID().toString()
                : request.requestKey().trim();

        // M1-002：学生 → 房间 → 占用与预约。等待房间锁后需读取最新已提交的座位状态。
        accounts.lockForReservation(user.id());
        ReservationRow existing = store.findReservationByRequestKey(requestKey);
        if (existing != null) {
            if (existing.studentId() != user.id()) {
                throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "同一请求标识已被其他用户使用");
            }
            return toDto(existing);
        }

        roomService.lockForReservation(request.roomId());
        LocalDateTime now = now();
        LocalDate today = now.toLocalDate();
        if (request.date().isBefore(today) || request.date().isAfter(today.plusDays(2))) {
            throw ApiException.validation("date", "仅允许预约今天、明天或后天的时段");
        }
        LocalTime startLocal = parseWholeHour("start", request.start());
        LocalTime endLocal = parseWholeHour("end", request.end());
        if (!endLocal.isAfter(startLocal)) {
            throw ApiException.validation("end", "结束时间必须晚于开始时间");
        }
        long hours = Duration.between(startLocal, endLocal).toHours();
        if (hours < 1 || hours > maxBookingHours) {
            throw ApiException.validation("end", "单次预约时长须为 1～" + maxBookingHours + " 小时");
        }
        LocalDateTime startAt = LocalDateTime.of(request.date(), startLocal);
        LocalDateTime endAt = LocalDateTime.of(request.date(), endLocal);
        if (!startAt.isAfter(now)) {
            throw ApiException.validation("start", "预约开始时间必须晚于当前时间");
        }

        List<RestrictionRow> activeRestrictions = store.findActiveRestrictions(user.id(), now);
        if (!activeRestrictions.isEmpty()) {
            LocalDateTime until = activeRestrictions.get(0).endTime();
            throw ApiException.conflict("BOOKING_RESTRICTED",
                    "当前处于暂停新预约期间，预计恢复时间：" + until.format(DISPLAY_DT_FMT));
        }

        RoomDetailDTO room = roomService.getInternalRoomSnapshot(request.roomId());
        SeatDetailDTO seat = seatService.getInternalSeatSnapshot(request.seatId());
        if (!seat.roomId().equals(room.id())) {
            throw ApiException.badRequest("SEAT_ROOM_MISMATCH", "座位与所选自习室不匹配");
        }
        if (room.status() != ResourceStatus.NORMAL || seat.status() != ResourceStatus.NORMAL) {
            throw ApiException.conflict("RESOURCE_UNAVAILABLE", "目标自习室或座位当前不可预约");
        }

        AccountDirectory.Account account = accounts.find(user.id());
        if (room.departmentId() != null
                && (account == null || !room.departmentId().equals(account.departmentId()))) {
            throw ApiException.forbidden();
        }
        if (!isWithinOpeningTimes(room.openingTimes(), request.date().getDayOfWeek().getValue(), startLocal, endLocal)) {
            throw ApiException.conflict("OUTSIDE_OPENING_TIME", "所选预约时段不在该自习室开放时间内");
        }

        List<ConstraintRow> conflicts = store.lockOverlappingConstraints(room.id(), seat.id(), startAt, endAt);
        if (!conflicts.isEmpty()) {
            String src = conflicts.get(0).sourceModule();
            if ("M3".equals(src)) {
                throw ApiException.conflict("ROOM_UNDER_MAINTENANCE", "该自习室正在维修下架中，暂不可预约");
            }
            if ("M2".equals(src)) {
                throw ApiException.conflict("ROOM_OCCUPIED_BY_M2", "该时段已被整教室活动占用，暂不可预约");
            }
            throw ApiException.conflict("SEAT_OCCUPIED", "该座位在所选时段已被预约");
        }

        List<ReservationRow> studentOverlap = store.lockOverlappingStudentReservations(user.id(), startAt, endAt);
        if (!studentOverlap.isEmpty()) {
            throw ApiException.conflict("STUDENT_TIME_CONFLICT", "您在该时段已有其他有效座位预约");
        }

        long id;
        try {
            id = store.insertReservation(requestKey, user.id(), room.id(), seat.id(), startAt, endAt);
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            // 不同学生可在不同房间同时提交同一个请求标识，由唯一键裁决。
            throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "同一请求标识已被其他用户使用");
        }
        store.insertSeatConstraint(room.id(), seat.id(), "M1", Long.toString(id), startAt, endAt);

        // M1-008: 创建时距开始不足 15 分钟，立即发送预约提醒（发送失败不阻塞预约创建）
        if (!startAt.isAfter(now.plusMinutes(15))) {
            sendImmediatePreStartReminder(id, user.id(), room, seat, startAt, endAt, now);
        }

        return toDto(store.findReservationById(id, false));
    }

    @Transactional
    public ReservationDTO cancelByStudent(CurrentUser user, long reservationId, CancelReservationRequest request) {
        M1Access.requireStudent(user);
        ReservationRow row = store.findReservationById(reservationId, true);
        if (row == null) {
            throw ApiException.notFound("RESERVATION_NOT_FOUND", "预约记录不存在");
        }
        if (row.studentId() != user.id()) {
            throw ApiException.forbidden();
        }
        if (!"PENDING_CHECKIN".equals(row.status())) {
            throw ApiException.conflict("RESERVATION_NOT_CANCELLABLE", "当前状态的预约不可取消");
        }
        LocalDateTime now = now();
        if (now.isAfter(row.startTime().minusMinutes(15))) {
            throw ApiException.conflict("CANCEL_DEADLINE_PASSED", "距离预约开始不足 15 分钟，不可取消");
        }
        String remark = (request != null && request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim() : null;
        store.cancelReservation(reservationId, "STUDENT_CANCEL", remark, now, user.id());
        store.releaseConstraint("M1", Long.toString(reservationId), now, "STUDENT_CANCEL");

        // M1-005: 自然周内第 3 次主动取消暂停新预约 24 小时
        LocalDate monday = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int weeklyCancels = store.countWeeklyStudentCancels(
                user.id(), monday.atStartOfDay(), monday.plusWeeks(1).atStartOfDay());
        if (weeklyCancels >= 3) {
            store.upsertRestriction(user.id(), "WEEKLY_CANCEL", monday, reservationId, now, now.plusHours(24));
        }

        return toDto(store.findReservationById(reservationId, false));
    }

    @Transactional
    public ReservationDTO cancelByAdmin(CurrentUser user, long reservationId, AdminCancelRequest request) {
        var scope = M1Access.requireAdminScope(user);
        String reason = request == null || request.reason() == null ? "" : request.reason().trim();
        if (reason.isBlank()) {
            throw ApiException.validation("reason", "管理员取消必须填写原因");
        }
        ReservationRow row = store.findReservationById(reservationId, true);
        if (row == null) {
            throw ApiException.notFound("RESERVATION_NOT_FOUND", "预约记录不存在");
        }
        RoomDetailDTO room = safeRoom(row.roomId());
        if (!scope.allowsRoom(row.roomId(), room == null ? null : room.departmentId())) {
            throw ApiException.forbidden();
        }
        if (!"PENDING_CHECKIN".equals(row.status()) && !"CHECKED_IN".equals(row.status())) {
            throw ApiException.conflict("RESERVATION_NOT_CANCELLABLE", "当前状态的预约不可取消");
        }
        LocalDateTime now = now();
        String beforeStatus = row.status();
        store.cancelReservation(reservationId, "ADMIN_CANCEL", reason, now, user.id());
        store.releaseConstraint("M1", Long.toString(reservationId), now, "ADMIN_CANCEL");

        notifyAdminCancel(row, room, reason, now);
        appendAudit("m1-admin-cancel:" + reservationId + ":" + user.id(),
                row.roomId(), room == null ? null : room.departmentId(), user.id(),
                Long.toString(reservationId), "ADMIN_CANCEL_RESERVATION", beforeStatus, "CANCELLED", reason, now);

        return toDto(store.findReservationById(reservationId, false));
    }

    private void sendImmediatePreStartReminder(
            long reservationId, long studentId, RoomDetailDTO room, SeatDetailDTO seat,
            LocalDateTime startAt, LocalDateTime endAt, LocalDateTime now) {
        String content = String.format("预约提醒：您预约的 %s 座位 %s（%s %s-%s）即将开始，请及时签到。",
                room.roomName(), seat.seatNo(), startAt.toLocalDate(),
                startAt.format(HHMM_FMT), endAt.format(HHMM_FMT));
        try {
            if (notifyService.isPresent()) {
                notifyService.get().submit(new NotifyContracts.Notification(
                        "m1-prestart:" + reservationId, NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                        Long.toString(reservationId), room.id(), room.departmentId(),
                        List.of(studentId), "PRE_START", content));
            }
            store.tryInsertNotificationRecord(reservationId, studentId, "PRE_START", content, now, now, "SENT", null);
        } catch (RuntimeException ex) {
            String msg = ex.getMessage() == null || ex.getMessage().isBlank() ? "通知服务调用失败" : ex.getMessage();
            store.tryInsertNotificationRecord(reservationId, studentId, "PRE_START", content, now, null, "FAILED",
                    msg.length() > 250 ? msg.substring(0, 250) : msg);
        }
    }

    private void notifyAdminCancel(ReservationRow row, RoomDetailDTO room, String reason, LocalDateTime now) {
        String roomName = room == null ? ("空间#" + row.roomId()) : room.roomName();
        String content = String.format("预约取消通知：管理员已取消您在 %s（%s %s-%s）的座位预约，原因：%s。本次取消不计入您的主动取消或违约次数。",
                roomName, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT), reason);
        try {
            if (notifyService.isPresent()) {
                notifyService.get().submit(new NotifyContracts.Notification(
                        "m1-admin-cancel-notify:" + row.id(), NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                        Long.toString(row.id()), row.roomId(), room == null ? null : room.departmentId(),
                        List.of(row.studentId()), "RESERVATION_CANCELLED", content));
            }
            store.tryInsertNotificationRecord(row.id(), row.studentId(), "RESERVATION_CANCELLED", content, now, now, "SENT", null);
        } catch (RuntimeException ex) {
            String msg = ex.getMessage() == null || ex.getMessage().isBlank() ? "通知服务调用失败" : ex.getMessage();
            store.tryInsertNotificationRecord(row.id(), row.studentId(), "RESERVATION_CANCELLED", content, now, null, "FAILED",
                    msg.length() > 250 ? msg.substring(0, 250) : msg);
        }
    }

    private void appendAudit(
            String key, long roomId, Long departmentId, long operatorId, String businessId,
            String action, String beforeStatus, String afterStatus, String detail, LocalDateTime now) {
        if (notifyService.isEmpty()) {
            return;
        }
        notifyService.get().append(new NotifyContracts.Audit(
                key, NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                businessId, roomId, departmentId, operatorId, action,
                beforeStatus, afterStatus, detail, NotifyContracts.Result.SUCCESS, toOffset(now)));
    }

    static boolean isWithinOpeningTimes(List<OpeningTimeDTO> slots, int weekday, LocalTime start, LocalTime end) {
        if (slots == null || slots.isEmpty()) {
            return false;
        }
        List<OpeningTimeDTO> enabled = slots.stream()
                .filter(s -> s.isEnabled() && s.weekday() != null && s.weekday() == weekday)
                .sorted(Comparator.comparing(OpeningTimeDTO::openTime))
                .toList();
        if (enabled.isEmpty()) {
            return false;
        }
        // Merge contiguous/adjacent slots so e.g. [08:00-12:00] + [12:00-22:00] covers [10:00-14:00].
        LocalTime curStart = enabled.get(0).openTime();
        LocalTime curEnd = enabled.get(0).closeTime();
        for (int i = 1; i < enabled.size(); i++) {
            OpeningTimeDTO next = enabled.get(i);
            if (!next.openTime().isAfter(curEnd)) {
                if (next.closeTime().isAfter(curEnd)) {
                    curEnd = next.closeTime();
                }
            } else {
                if (!start.isBefore(curStart) && !end.isAfter(curEnd)) {
                    return true;
                }
                curStart = next.openTime();
                curEnd = next.closeTime();
            }
        }
        return !start.isBefore(curStart) && !end.isAfter(curEnd);
    }

    static LocalTime parseWholeHour(String field, String value) {
        if (value == null || !value.matches("^([01]\\d|2[0-3]):00$")) {
            throw ApiException.validation(field, "时间必须为整点 HH:00 格式");
        }
        return LocalTime.parse(value + ":00");
    }

    List<ReservationDTO> toDtos(List<ReservationRow> rows) {
        Map<Long, RoomDetailDTO> roomCache = new HashMap<>();
        Map<Long, SeatDetailDTO> seatCache = new HashMap<>();
        Map<Long, AccountDirectory.Account> userCache = new HashMap<>();
        List<ReservationDTO> result = new ArrayList<>(rows.size());
        for (ReservationRow row : rows) {
            RoomDetailDTO room = roomCache.computeIfAbsent(row.roomId(), this::safeRoom);
            SeatDetailDTO seat = seatCache.computeIfAbsent(row.seatId(), this::safeSeat);
            AccountDirectory.Account acc = userCache.computeIfAbsent(row.studentId(), this::safeAccount);
            result.add(buildDto(row, room, seat, acc));
        }
        return result;
    }

    ReservationDTO toDto(ReservationRow row) {
        return buildDto(row, safeRoom(row.roomId()), safeSeat(row.seatId()), safeAccount(row.studentId()));
    }

    private ReservationDTO buildDto(
            ReservationRow row, RoomDetailDTO room, SeatDetailDTO seat, AccountDirectory.Account acc) {
        String code = "RES-" + row.startTime().format(CODE_DATE_FMT) + "-" + String.format("%03d", row.id());
        return new ReservationDTO(
                row.id(),
                code,
                row.requestKey(),
                row.studentId(),
                acc == null ? null : acc.name(),
                row.roomId(),
                room == null ? null : room.roomName(),
                room == null ? null : room.building(),
                row.seatId(),
                seat == null ? null : seat.seatNo(),
                row.startTime().toLocalDate().toString(),
                row.startTime().format(HHMM_FMT),
                row.endTime().format(HHMM_FMT),
                toOffset(row.startTime()),
                toOffset(row.endTime()),
                displayStatus(row.status(), row.cancelReason()),
                row.status(),
                toOffset(row.checkedInAt()),
                row.cancelReason(),
                displayCancelReason(row.cancelReason(), row.cancelRemark()),
                toOffset(row.cancelledAt()),
                toOffset(row.createdAt()));
    }

    private RoomDetailDTO safeRoom(long roomId) {
        try {
            return roomService.getInternalRoomSnapshot(roomId);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private SeatDetailDTO safeSeat(long seatId) {
        try {
            return seatService.getInternalSeatSnapshot(seatId);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private AccountDirectory.Account safeAccount(long userId) {
        try {
            return accounts.find(userId);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }
}
