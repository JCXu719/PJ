package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.service.RoomService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class M1ScheduledJobs {

    private static final DateTimeFormatter HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final M1Store store;
    private final RoomService roomService;
    private final Optional<NotifyService> notifyService;
    private final Clock clock;

    @Autowired
    public M1ScheduledJobs(M1Store store, RoomService roomService, Optional<NotifyService> notifyService) {
        this(store, roomService, notifyService, Clock.system(BEIJING));
    }

    M1ScheduledJobs(M1Store store, RoomService roomService, Optional<NotifyService> notifyService, Clock clock) {
        this.store = store;
        this.roomService = roomService;
        this.notifyService = notifyService;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${m1.jobs.delay-ms:60000}")
    @Transactional
    public void processTimeoutsAndCompletions() {
        LocalDateTime now = now();
        store.completeEndedCheckedIn(now);
        store.releaseEndedM1Constraints(now);

        List<ReservationRow> timedOut = store.findTimedOutPending(now.minusMinutes(15));
        for (ReservationRow candidate : timedOut) {
            ReservationRow locked = store.findReservationById(candidate.id(), true);
            if (locked == null || !"PENDING_CHECKIN".equals(locked.status())) {
                continue;
            }
            LocalDateTime occurredAt = locked.startTime().plusMinutes(15);
            if (occurredAt.isAfter(now)) {
                continue;
            }
            store.cancelReservation(locked.id(), "NO_SHOW", "超过预约开始后 15 分钟未签到", now, null);
            store.releaseConstraint("M1", Long.toString(locked.id()), now, "NO_SHOW");
            store.insertViolationIgnore(locked.id(), locked.studentId(), occurredAt);

            LocalDate monthStart = occurredAt.toLocalDate().withDayOfMonth(1);
            int monthlyCount = store.countMonthlyValidViolations(
                    locked.studentId(), monthStart.atStartOfDay(), monthStart.plusMonths(1).atStartOfDay());
            boolean triggered = monthlyCount >= 3;
            if (triggered) {
                store.upsertRestriction(
                        locked.studentId(), "MONTHLY_NO_SHOW", monthStart, locked.id(), now, now.plusDays(7));
            }
            notifyTimeout(locked, triggered, now);
        }
    }

    @Scheduled(fixedDelayString = "${m1.jobs.reminder-delay-ms:60000}")
    @Transactional
    public void processReminders() {
        LocalDateTime now = now();
        for (ReservationRow row : store.findUpcomingPendingForReminder(now, now.plusMinutes(15))) {
            sendReminder(row, "PRE_START", "预约开始前 15 分钟提醒", now);
        }
        for (ReservationRow row : store.findNoShowReminderCandidates(now.minusMinutes(15), now.minusMinutes(10))) {
            sendReminder(row, "NO_SHOW_REMINDER", "未签到提醒（距离超时仅剩不足 5 分钟）", now);
        }
    }

    private void sendReminder(ReservationRow row, String type, String prefix, LocalDateTime now) {
        RoomDetailDTO room = safeRoom(row.roomId());
        String roomName = room == null ? ("自习室#" + row.roomId()) : room.roomName();
        String content = String.format("%s：您在 %s（%s %s-%s）的座位预约请及时完成签到。",
                prefix, roomName, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT));
        String key = "m1-remind:" + type + ":" + row.id();
        deliverNotification(row, room, type, key, content, now);
    }

    private void notifyTimeout(ReservationRow row, boolean triggeredRestriction, LocalDateTime now) {
        RoomDetailDTO room = safeRoom(row.roomId());
        String roomName = room == null ? ("自习室#" + row.roomId()) : room.roomName();
        String extra = triggeredRestriction ? " 本自然月有效未签到违约已达 3 次，已暂停新预约权限 7 天（已有有效预约不受影响）。" : "";
        String content = String.format("超时取消与违约通知：您在 %s（%s %s-%s）的预约超过开始后 15 分钟未签到，系统已自动取消并记录一次违约。%s",
                roomName, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT), extra);
        deliverNotification(row, room, "RESERVATION_CANCELLED", "m1-noshow:" + row.id(), content, now);
    }

    private void deliverNotification(
            ReservationRow row, RoomDetailDTO room, String type, String key, String content, LocalDateTime now) {
        try {
            if (notifyService.isPresent()) {
                notifyService.get().submit(new NotifyContracts.Notification(
                        key, NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                        Long.toString(row.id()), row.roomId(), room == null ? null : room.departmentId(),
                        List.of(row.studentId()), type, content));
            }
            store.tryInsertNotificationRecord(row.id(), row.studentId(), type, content, now, now, "SENT", null);
        } catch (RuntimeException ex) {
            String msg = ex.getMessage() == null || ex.getMessage().isBlank() ? "通知投递失败" : ex.getMessage();
            store.tryInsertNotificationRecord(row.id(), row.studentId(), type, content, now, null, "FAILED",
                    msg.length() > 250 ? msg.substring(0, 250) : msg);
        }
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
