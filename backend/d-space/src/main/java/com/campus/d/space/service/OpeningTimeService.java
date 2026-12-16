package com.campus.d.space.service;

import com.campus.common.api.FieldViolation;
import com.campus.common.exception.ApiException;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.RoomOpeningTime;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.OpeningTimeDTO;
import com.campus.d.space.dto.OpeningTimeListData;
import com.campus.d.space.dto.OpeningTimeSlotInput;
import com.campus.d.space.dto.ReplaceOpeningTimesRequest;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomOpeningTimeMapper;
import com.campus.d.space.mapper.RoomScope;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OpeningTimeService {

    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int INSERT_BATCH_SIZE = 500;

    private final RbacClient rbac;
    private final RoomMapper rooms;
    private final RoomOpeningTimeMapper times;
    private final Optional<SpaceAuditPort> audit;
    private final TransactionTemplate readOnly;
    private final TransactionTemplate write;

    public OpeningTimeService(RbacClient rbac, RoomMapper rooms, RoomOpeningTimeMapper times,
            PlatformTransactionManager transactions, Optional<SpaceAuditPort> audit) {
        this.rbac = rbac;
        this.rooms = rooms;
        this.times = times;
        this.audit = audit;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
        this.write = new TransactionTemplate(transactions);
    }

    public OpeningTimeListData list(String authorization, ViewMode mode, Long roomId, Integer weekday, Boolean enabled) {
        RoomScope scope = RoomAccess.scope(rbac.me(authorization), mode);
        return readOnly.execute(tx -> {
            requireAccess(scope, rooms.findById(roomId));
            return response(times.search(roomId, weekday, enabled));
        });
    }

    public OpeningTimeListData replace(String authorization, Long roomId, ReplaceOpeningTimesRequest request) {
        var viewer = rbac.me(authorization);
        RoomScope scope = RoomAccess.scope(viewer, ViewMode.ADMIN);
        List<OpeningTimeSlotInput> slots = request.slots();
        validate(slots);
        return write.execute(tx -> {
            Room room = rooms.findByIdForUpdate(roomId);
            requireAccess(scope, room);
            if (room.getStatus() == ResourceStatus.RETIRED) {
                throw ApiException.conflict("ROOM_RETIRED", "已注销空间禁止配置开放时间");
            }
            SpaceAuditPort port = audit.orElseThrow(SpaceAuditPort::unavailable);
            int before = times.deleteByRoomId(roomId);
            insert(roomId, slots);
            var saved = times.findByRoomId(roomId);
            if (saved.size() != slots.size()) {
                throw new IllegalStateException("开放时段回读数量不一致");
            }
            var result = response(saved);
            String detail = "整周开放时段替换：原 " + before + " 条，新 " + saved.size() + " 条";
            String status = room.getStatus().name();
            var event = new SpaceAuditPort.Event(UUID.randomUUID().toString(), "D", "ROOM", roomId.toString(),
                    roomId, room.getDepartmentId(), viewer.id(), "REPLACE_OPENING_TIMES", status, status,
                    detail, "SUCCESS", OffsetDateTime.now(BEIJING));
            SpaceAuditPort.requireReceipt(port, event);
            return result;
        });
    }

    private void requireAccess(RoomScope scope, Room room) {
        if (room == null) {
            throw ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录");
        }
        if (!RoomAccess.canRead(scope, room)) {
            throw ApiException.forbidden();
        }
    }

    private void insert(Long roomId, List<OpeningTimeSlotInput> slots) {
        // 限制单条 SQL 大小，所有批次共享同一事务。清空时不生成空 VALUES。
        for (int start = 0; start < slots.size(); start += INSERT_BATCH_SIZE) {
            var batch = slots.subList(start, Math.min(start + INSERT_BATCH_SIZE, slots.size()));
            try {
                if (times.insertSlots(roomId, batch) != batch.size()) {
                    throw new IllegalStateException("开放时段写入数量不一致");
                }
            } catch (DuplicateKeyException ex) {
                throw duplicate();
            }
        }
    }

    private void validate(List<OpeningTimeSlotInput> slots) {
        // 在排序前校验，确保错误路径指向原请求数组。
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            if (!slot.closeTime().isAfter(slot.openTime())) {
                String message = TIME.format(slot.closeTime()) + " 必须晚于 " + TIME.format(slot.openTime());
                throw new ApiException(HttpStatus.BAD_REQUEST, "OPENING_TIME_INVALID_RANGE",
                        "开放结束时间必须晚于开始时间且不可跨日",
                        List.of(new FieldViolation("slots[" + i + "].closeTime", message)));
            }
        }

        record Interval(int weekday, LocalTime start, LocalTime end) {
        }
        var seen = new HashSet<Interval>();
        for (var slot : slots) {
            if (!seen.add(new Interval(slot.weekday(), slot.openTime(), slot.closeTime()))) {
                throw duplicate();
            }
        }

        var enabled = slots.stream().filter(OpeningTimeSlotInput::isEnabled)
                .sorted(Comparator.comparingInt(OpeningTimeSlotInput::weekday)
                        .thenComparing(OpeningTimeSlotInput::openTime))
                .toList();
        for (int i = 1; i < enabled.size(); i++) {
            var previous = enabled.get(i - 1);
            var current = enabled.get(i);
            if (current.weekday() == previous.weekday() && current.openTime().isBefore(previous.closeTime())) {
                throw ApiException.conflict("OPENING_TIME_OVERLAP", "星期 " + current.weekday() + " 的启用开放时段发生重叠");
            }
        }
    }

    private static ApiException duplicate() {
        // 暂定错误码，待同步 D-Space OpenAPI。
        return ApiException.conflict("OPENING_TIME_DUPLICATE", "同一星期的开放时段不能重复");
    }

    private OpeningTimeListData response(List<RoomOpeningTime> rows) {
        return new OpeningTimeListData(rows.stream().map(slot -> new OpeningTimeDTO(
                slot.getId(), slot.getRoomId(), slot.getWeekday(), slot.getOpenTime(), slot.getCloseTime(),
                slot.getIsEnabled(), slot.getCreatedAt().atOffset(BEIJING), slot.getUpdatedAt().atOffset(BEIJING)))
                .toList());
    }
}
