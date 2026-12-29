package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.common.exception.ApiException;
import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.service.RoomService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * M2 -> M1 整教室预约占用与回滚联动服务（对应 docs/requirements/integrations/m1-reserve-integration.md）。
 */
@Service
public class ClassroomOccupationService {

    private static final DateTimeFormatter HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm");

    public record OccupationResult(String applicationId, long roomId, int cancelledPendingCount, String status) {
    }

    private final M1Store store;
    private final RoomService roomService;
    private final Optional<NotifyService> notifyService;
    private final Clock clock;

    @Autowired
    public ClassroomOccupationService(M1Store store, RoomService roomService, Optional<NotifyService> notifyService) {
        this(store, roomService, notifyService, Clock.system(BEIJING));
    }

    ClassroomOccupationService(
            M1Store store, RoomService roomService, Optional<NotifyService> notifyService, Clock clock) {
        this.store = store;
        this.roomService = roomService;
        this.notifyService = notifyService;
        this.clock = clock;
    }

    @Transactional
    public OccupationResult occupyRoom(
            String applicationId, long roomId, LocalDateTime startTime, LocalDateTime endTime, long operatorId) {
        if (applicationId == null || applicationId.isBlank() || startTime == null || endTime == null || !endTime.isAfter(startTime)) {
            throw ApiException.badRequest("INVALID_ARGUMENT", "整教室占用参数不完整或时段不合法");
        }
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        List<ConstraintRow> existingConstraints = store.findActiveConstraintsInRange(startTime, endTime, roomId);
        for (ConstraintRow constraint : existingConstraints) {
            if ("M3".equals(constraint.sourceModule())) {
                throw ApiException.conflict("ROOM_UNDER_MAINTENANCE",
                        "该教室存在生效中的维修限制，暂不可办理整教室占用");
            }
            if ("M2".equals(constraint.sourceModule()) && !applicationId.equals(constraint.sourceId())) {
                throw ApiException.conflict("ROOM_ALREADY_OCCUPIED",
                        "该教室目标时段已被其他整教室申请占用");
            }
        }
        List<ReservationRow> overlapping = store.lockOverlappingRoomReservations(roomId, startTime, endTime);
        boolean hasCheckedIn = overlapping.stream().anyMatch(r -> "CHECKED_IN".equals(r.status()));
        if (hasCheckedIn) {
            throw ApiException.conflict("ROOM_HAS_CHECKED_IN_RESERVATIONS",
                    "该时段存在已签到的个人座位预约，整教室申请不可按原时段生效");
        }

        RoomDetailDTO room = safeRoom(roomId);
        String roomName = room == null ? ("自习室#" + roomId) : room.roomName();
        int cancelled = 0;
        for (ReservationRow row : overlapping) {
            if (!"PENDING_CHECKIN".equals(row.status())) {
                continue;
            }
            store.cancelReservation(row.id(), "ROOM_BOOKING", "整教室活动审批通过（申请 " + applicationId + "）", now, operatorId);
            store.releaseConstraint("M1", Long.toString(row.id()), now, "ROOM_BOOKING");
            cancelled++;
            notifyRoomBookingCancel(row, room, roomName, applicationId, now);
        }

        store.upsertM2Constraint(roomId, applicationId, startTime, endTime);
        if (notifyService.isPresent()) {
            notifyService.get().append(new NotifyContracts.Audit(
                    "m1-m2-occupy:" + applicationId, NotifyContracts.Source.M1, NotifyContracts.Business.ROOM,
                    applicationId, roomId, room == null ? null : room.departmentId(), operatorId,
                    "M2_OCCUPY_ROOM", null, "ACTIVE",
                    "整教室占用生效，取消冲突待签到预约 " + cancelled + " 条",
                    NotifyContracts.Result.SUCCESS, toOffset(now)));
        }
        return new OccupationResult(applicationId, roomId, cancelled, "ACTIVE");
    }

    @Transactional
    public OccupationResult releaseRoom(String applicationId, long roomId, long operatorId, String reason) {
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        String releaseReason = (reason == null || reason.isBlank()) ? "M2_APPLICATION_RELEASED" : reason.trim();
        int released = store.releaseConstraint("M2", applicationId, now, releaseReason);
        if (released > 0 && notifyService.isPresent()) {
            RoomDetailDTO room = safeRoom(roomId);
            notifyService.get().append(new NotifyContracts.Audit(
                    "m1-m2-release:" + applicationId, NotifyContracts.Source.M1, NotifyContracts.Business.ROOM,
                    applicationId, roomId, room == null ? null : room.departmentId(), operatorId,
                    "M2_RELEASE_ROOM", "ACTIVE", "RELEASED", releaseReason,
                    NotifyContracts.Result.SUCCESS, toOffset(now)));
        }
        return new OccupationResult(applicationId, roomId, 0, "RELEASED");
    }

    private void notifyRoomBookingCancel(
            ReservationRow row, RoomDetailDTO room, String roomName, String applicationId, LocalDateTime now) {
        String content = String.format("整教室占用取消通知：因 %s 审批通过整教室活动（%s），您在 %s %s-%s 的座位预约已自动取消，不计入主动取消或违约次数。",
                roomName, applicationId, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT));
        try {
            if (notifyService.isPresent()) {
                notifyService.get().submit(new NotifyContracts.Notification(
                        "m1-m2-cancel:" + applicationId + ":" + row.id(),
                        NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
                        Long.toString(row.id()), row.roomId(), room == null ? null : room.departmentId(),
                        List.of(row.studentId()), "RESERVATION_CANCELLED", content));
            }
            store.tryInsertNotificationRecord(row.id(), row.studentId(), "RESERVATION_CANCELLED", content, now, now, "SENT", null);
        } catch (RuntimeException ex) {
            String msg = ex.getMessage() == null || ex.getMessage().isBlank() ? "通知发送失败" : ex.getMessage();
            store.tryInsertNotificationRecord(row.id(), row.studentId(), "RESERVATION_CANCELLED", content, now, null, "FAILED",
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
}
