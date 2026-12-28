package com.campus.m1;

import static com.campus.m1.M1Contracts.*;

import com.campus.d.notifyaudit.NotifyContracts;
import com.campus.d.notifyaudit.NotifyService;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SpaceReservationPort;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 实现 D-Space 的 SpaceReservationPort（D-S-007/008）：
 * 在模块化单体内共享同一数据库事务，保障空间/座位停用或注销与 M1 预约联动的一致性。
 */
@Component
public class M1SpaceReservationAdapter implements SpaceReservationPort {

    private static final DateTimeFormatter HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final M1Store store;
    private final RoomService roomService;
    private final Optional<NotifyService> notifyService;
    private final Clock clock;

    @Autowired
    public M1SpaceReservationAdapter(
            M1Store store, @Lazy RoomService roomService, Optional<NotifyService> notifyService) {
        this(store, roomService, notifyService, Clock.system(BEIJING));
    }

    M1SpaceReservationAdapter(
            M1Store store, RoomService roomService, Optional<NotifyService> notifyService, Clock clock) {
        this.store = store;
        this.roomService = roomService;
        this.notifyService = notifyService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Decision coordinate(long roomId, Long seatId, ResourceStatus before, ResourceStatus target) {
        if (target == ResourceStatus.NORMAL) {
            return Decision.READY;
        }
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        List<ReservationRow> active = store.lockActiveReservationsForResource(roomId, seatId, now);
        if (target == ResourceStatus.RETIRED) {
            return active.isEmpty() ? Decision.READY : Decision.ACTIVE_RESERVATIONS;
        }
        if (target == ResourceStatus.DISABLED) {
            RoomDetailDTO room = safeRoom(roomId);
            String roomName = room == null ? ("自习室#" + roomId) : room.roomName();
            for (ReservationRow row : active) {
                if (!"PENDING_CHECKIN".equals(row.status())) {
                    continue;
                }
                store.cancelReservation(row.id(), "ROOM_DISABLED", "管理员停用自习室或座位", now, null);
                store.releaseConstraint("M1", Long.toString(row.id()), now, "ROOM_DISABLED");
                notifyDisabled(row, room, roomName, now);
            }
            return Decision.READY;
        }
        return Decision.READY;
    }

    private void notifyDisabled(ReservationRow row, RoomDetailDTO room, String roomName, LocalDateTime now) {
        String content = String.format("资源停用取消通知：因 %s 临时停用，您在 %s %s-%s 的座位预约已自动取消，不计入您的主动取消或违约次数。",
                roomName, row.startTime().toLocalDate(),
                row.startTime().format(HHMM_FMT), row.endTime().format(HHMM_FMT));
        try {
            if (notifyService.isPresent()) {
                notifyService.get().submit(new NotifyContracts.Notification(
                        "m1-room-disabled:" + row.id(), NotifyContracts.Source.M1, NotifyContracts.Business.RESERVATION,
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
