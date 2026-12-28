package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class M1ScheduledJobs {

    private static final Logger LOG = LoggerFactory.getLogger(M1ScheduledJobs.class);
    private static final DateTimeFormatter HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final M1Store store;
    private final RoomService roomService;
    private final Optional<NotifyService> notifyService;
    private final Clock clock;

    private final SeatService seats;
    private final TransactionTemplate transactions;

    @Autowired
    public M1ScheduledJobs(M1Store store, RoomService roomService, Optional<NotifyService> notifyService,
            SeatService seats, TransactionTemplate transactions) {
        this(store, roomService, notifyService, seats, transactions, Clock.system(BEIJING));
    }

    M1ScheduledJobs(M1Store store, RoomService roomService, Optional<NotifyService> notifyService,
            SeatService seats, TransactionTemplate transactions, Clock clock) {
        this.seats = seats;
        this.transactions = transactions;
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
            if (!occurredAt.isBefore(now)) {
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
    public void processReminders() {
        LocalDateTime now = now();
        processWindow("PRE_START", "预约开始前 15 分钟提醒", now, now.plusMinutes(15));
        processWindow("NO_SHOW_REMINDER", "未签到提醒", now.minusMinutes(15), now.minusMinutes(10));
    }

    private void processWindow(String type, String prefix, LocalDateTime lower, LocalDateTime upper) {
        long cursor = 0;
        while (true) {
            var batch = store.reminderBatch(type, lower, upper, cursor);
            for (var candidate : batch) {
                try {
                    transactions.executeWithoutResult(tx -> sendReminder(candidate.id(), type, prefix));
                } catch (RuntimeException failure) {
                    LOG.warn("预约提醒处理异常 reservationId={} type={}", candidate.id(), type, failure);
                }
                cursor = candidate.id();
            }
            if (batch.size() < 100) return;
        }
    }

    private void sendReminder(long id, String type, String prefix) {
        // 候选列表不加锁，入队前复核签到、取消和提醒窗口。
        var row = store.findReservationById(id, true);
        if (row == null || !"PENDING_CHECKIN".equals(row.status())) return;
        var now = now();
        if ("PRE_START".equals(type)) {
            if (!row.startTime().isAfter(now) || row.startTime().isAfter(now.plusMinutes(15))) return;
        } else if (now.isBefore(row.startTime().plusMinutes(10)) || !now.isBefore(row.startTime().plusMinutes(15))) {
            return;
        }
        RoomDetailDTO room = safeRoom(row.roomId());
        String roomName = room == null ? ("自习室#" + row.roomId()) : room.roomName();
        String seatNo = seats.getInternalSeatSnapshot(row.seatId()).seatNo();
        String content = String.format("%s：您在 %s 座位 %s（%s %s-%s）的预约请及时签到。",
                prefix, roomName, seatNo, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT));
        deliverNotification(row, room, type, content, now);
    }

    private void notifyTimeout(ReservationRow row, boolean triggeredRestriction, LocalDateTime now) {
        RoomDetailDTO room = safeRoom(row.roomId());
        String roomName = room == null ? ("自习室#" + row.roomId()) : room.roomName();
        String extra = triggeredRestriction ? " 本自然月有效未签到违约已达 3 次，已暂停新预约权限 7 天（已有有效预约不受影响）。" : "";
        String content = String.format("超时取消与违约通知：您在 %s（%s %s-%s）的预约超过开始后 15 分钟未签到，系统已自动取消并记录一次违约。%s",
                roomName, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT), extra);
        deliverNotification(row, room, "RESERVATION_CANCELLED", content, now);
    }

    private void deliverNotification(
            ReservationRow row, RoomDetailDTO room, String type, String content, LocalDateTime now) {
        M1Notifications.enqueue(store, notifyService, row.id(), row.studentId(), row.roomId(),
                room == null ? null : room.departmentId(), type, content, now);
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
