package com.campus.d.space.service;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.RoomOpeningTime;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.CreateRoomRequest;
import com.campus.d.space.dto.OpeningTimeDTO;
import com.campus.d.space.dto.RoomDTO;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.dto.RoomFields;
import com.campus.d.space.dto.UpdateRoomRequest;
import com.campus.d.space.dto.UpdateResourceStatusRequest;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomOpeningTimeMapper;
import com.campus.d.space.mapper.RoomQuery;
import com.campus.d.space.mapper.RoomScope;
import com.campus.d.space.mapper.SeatMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RoomService {

    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);

    private final RbacClient rbac;
    private final RoomMapper rooms;
    private final SeatMapper seats;
    private final RoomOpeningTimeMapper openingTimes;
    private final TransactionTemplate readOnly;
    private final TransactionTemplate write;
    private final Optional<SpaceAuditPort> audit;
    private final Optional<SpaceReservationPort> reservations;

    public RoomService(
            RbacClient rbac,
            RoomMapper rooms,
            SeatMapper seats,
            RoomOpeningTimeMapper openingTimes,
            PlatformTransactionManager transactions,
            Optional<SpaceAuditPort> audit,
            Optional<SpaceReservationPort> reservations) {
        this.reservations = reservations;
        this.audit = audit;
        this.write = new TransactionTemplate(transactions);
        this.rbac = rbac;
        this.rooms = rooms;
        this.seats = seats;
        this.openingTimes = openingTimes;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    public RoomDTO create(String authorization, CreateRoomRequest request) {
        var viewer = rbac.me(authorization);
        if (RoomAccess.scope(viewer, ViewMode.ADMIN).kind() != RoomScope.Kind.ALL) {
            throw ApiException.forbidden();
        }
        Map<Long, String> names = departmentNames(request);
        return write.execute(tx -> save(viewer.id(), null, request, names, "登记空间"));
    }

    public RoomDTO updateStatus(String authorization, Long roomId, UpdateResourceStatusRequest request) {
        var viewer = rbac.me(authorization);
        RoomScope scope = RoomAccess.statusScope(viewer, request.status());
        if (scope.kind() != RoomScope.Kind.ALL && !scope.roomIds().contains(roomId)) {
            throw ApiException.forbidden();
        }
        Map<Long, String> names = rbac.departments();
        return write.execute(tx -> {
            Room current = rooms.findByIdForUpdate(roomId);
            if (current == null) {
                throw ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录");
            }
            ResourceStatus before = current.getStatus();
            if (before == request.status()) {
                return toRoom(current, names);
            }
            if (before == ResourceStatus.RETIRED) {
                throw retired();
            }
            SpaceAuditPort port = audit.orElseThrow(SpaceAuditPort::unavailable);
            SpaceReservationPort.requireReady(reservations, roomId, null, before, request.status());
            if (rooms.updateStatus(roomId, before, request.status(), request.storedReason()) != 1) {
                throw ApiException.conflict("ROOM_STATUS_CONFLICT", "空间状态已变化，请刷新后重试");
            }
            RoomDTO saved = toRoom(findRoom(roomId), names);
            var event = new SpaceAuditPort.Event(
                    UUID.randomUUID().toString(), "D", "ROOM", roomId.toString(), roomId,
                    current.getDepartmentId(), viewer.id(), "UPDATE_ROOM_STATUS", before.name(),
                    saved.status().name(), request.reason(), "SUCCESS", OffsetDateTime.now(BEIJING));
            SpaceAuditPort.requireReceipt(port, event);
            return saved;
        });
    }

    public RoomDTO update(String authorization, Long id, UpdateRoomRequest request) {
        var viewer = rbac.me(authorization);
        RoomScope scope = RoomAccess.scope(viewer, ViewMode.ADMIN);
        if (scope.kind() != RoomScope.Kind.ALL && !scope.roomIds().contains(id)) {
            throw ApiException.forbidden();
        }
        Map<Long, String> names = departmentNames(request);
        return write.execute(tx -> {
            Room current = rooms.findByIdForUpdate(id);
            if (current == null) {
                throw ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录");
            }
            if (current.getStatus() == ResourceStatus.RETIRED) {
                throw retired();
            }
            List<String> changes = changedFields(current, request);
            // 暂行规则，待团队确认：ROOM 授权只能变更名称，其他字段必须与锁定行一致。
            if (scope.kind() == RoomScope.Kind.ROOM_IDS && !Set.of("roomName").containsAll(changes)) {
                throw ApiException.forbidden();
            }
            String detail = changes.isEmpty() ? "空间基础信息无变化" : "变更字段：" + String.join(",", changes);
            return save(viewer.id(), current, request, names, detail);
        });
    }

    private Map<Long, String> departmentNames(RoomFields request) {
        if (request.departmentId() == null) {
            return Map.of();
        }
        var names = rbac.departments();
        if (!names.containsKey(request.departmentId())) {
            throw ApiException.validation("departmentId", "所属院系不存在");
        }
        return names;
    }

    private RoomDTO save(
            long operatorId, Room current, RoomFields request, Map<Long, String> names, String detail) {
        Long id = current == null ? null : current.getId();
        if (rooms.codeExists(request.roomCode(), id)) {
            throw duplicateCode();
        }
        SpaceAuditPort port = audit.orElseThrow(SpaceAuditPort::unavailable);
        Room room = new Room();
        room.setId(id);
        room.setRoomCode(request.roomCode());
        room.setRoomName(request.roomName());
        room.setCampus(request.campus());
        room.setBuilding(request.building());
        room.setFloor(request.floor());
        room.setRoomType(request.roomType());
        room.setDepartmentId(request.departmentId());
        room.setCapacity(request.capacity());
        try {
            if (current == null) {
                if (rooms.insert(room) != 1 || room.getId() == null) {
                    throw new IllegalStateException("空间登记未返回主键");
                }
            } else if (rooms.update(room) != 1) {
                throw retired();
            }
        } catch (DuplicateKeyException ex) {
            // 预查与写入之间仍可能发生同编号并发登记，最终以唯一约束为准。
            throw duplicateCode();
        }
        Room saved = rooms.findById(room.getId());
        RoomDTO result = toRoom(saved, names);
        var event = new SpaceAuditPort.Event(
                UUID.randomUUID().toString(), "D", "ROOM", saved.getId().toString(), saved.getId(),
                saved.getDepartmentId(), operatorId, current == null ? "CREATE_ROOM" : "UPDATE_ROOM",
                current == null ? null : current.getStatus().name(), saved.getStatus().name(),
                detail, "SUCCESS", OffsetDateTime.now(BEIJING));
        SpaceAuditPort.requireReceipt(port, event);
        return result;
    }

    private List<String> changedFields(Room before, UpdateRoomRequest after) {
        var fields = new ArrayList<String>();
        if (!Objects.equals(before.getRoomCode(), after.roomCode())) {
            fields.add("roomCode");
        }
        if (!Objects.equals(before.getRoomName(), after.roomName())) {
            fields.add("roomName");
        }
        if (!Objects.equals(before.getCampus(), after.campus())) {
            fields.add("campus");
        }
        if (!Objects.equals(before.getBuilding(), after.building())) {
            fields.add("building");
        }
        if (!Objects.equals(before.getFloor(), after.floor())) {
            fields.add("floor");
        }
        if (!Objects.equals(before.getRoomType(), after.roomType())) {
            fields.add("roomType");
        }
        if (!Objects.equals(before.getDepartmentId(), after.departmentId())) {
            fields.add("departmentId");
        }
        if (!Objects.equals(before.getCapacity(), after.capacity())) {
            fields.add("capacity");
        }
        return fields;
    }

    private static ApiException duplicateCode() {
        return ApiException.conflict("ROOM_CODE_DUPLICATE", "空间编号已存在");
    }

    private static ApiException retired() {
        return ApiException.conflict("ROOM_RETIRED", "已注销空间禁止修改");
    }

    public PageResponse<RoomDTO> list(String authorization, ViewMode mode, RoomQuery query) {
        RoomScope scope = RoomAccess.scope(rbac.me(authorization), mode);
        if (scope.kind() == RoomScope.Kind.PUBLIC && query.status() != null
                && query.status() != ResourceStatus.NORMAL) {
            throw ApiException.forbidden();
        }
        // 先完成本机 HTTP 请求，防止等待 RBAC 时占用数据库连接。
        Map<Long, String> names = rbac.departments();
        return readOnly.execute(tx -> {
            var items = rooms.search(query, scope).stream().map(room -> toRoom(room, names)).toList();
            return new PageResponse<>(items, query.page(), query.size(), rooms.count(query, scope));
        });
    }

    public RoomDetailDTO get(String authorization, ViewMode mode, Long roomId) {
        RoomScope scope = RoomAccess.scope(rbac.me(authorization), mode);
        Map<Long, String> names = rbac.departments();
        return readOnly.execute(tx -> {
            Room room = findRoom(roomId);
            if (!RoomAccess.canRead(scope, room)) {
                throw ApiException.forbidden();
            }
            return detail(room, names);
        });
    }

    // 仅供已鉴权的内部服务展开授权范围，保留历史预约涉及的停用、注销空间。
    public Set<Long> getInternalRoomIdsForDepartments(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) return Set.of();
        return Set.copyOf(rooms.idsInDepartments(ids));
    }

    // 与房间、座位状态变更共用父行锁，持有至调用方事务结束。
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForReservation(long roomId) {
        Room room = rooms.findByIdForUpdate(roomId);
        if (room == null) {
            throw ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录");
        }
        if (room.getStatus() != ResourceStatus.NORMAL) {
            throw ApiException.conflict("RESOURCE_UNAVAILABLE", "目标自习室当前不可预约");
        }
    }

    // 仅供服务间鉴权后的内部入口使用。快照保留院系 ID，不跨模块查询展示名称。
    public RoomDetailDTO getInternalRoomSnapshot(Long roomId) {
        return readOnly.execute(tx -> detail(findRoom(roomId), Map.of()));
    }

    private Room findRoom(Long roomId) {
        Room room = rooms.findById(roomId);
        if (room == null) {
            throw ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录");
        }
        return room;
    }

    private RoomDetailDTO detail(Room room, Map<Long, String> names) {
        RoomDTO dto = toRoom(room, names);
        var summary = seats.summarizeByRoomId(room.getId());
        var slots = openingTimes.findByRoomId(room.getId()).stream().map(this::toOpeningTime).toList();
        return new RoomDetailDTO(
                dto.id(), dto.roomCode(), dto.roomName(), dto.campus(), dto.building(), dto.floor(),
                dto.roomType(), dto.departmentId(), dto.departmentName(), dto.capacity(), dto.status(),
                dto.statusReason(), dto.createdAt(), dto.updatedAt(), summary, slots);
    }

    private RoomDTO toRoom(Room room, Map<Long, String> names) {
        Long departmentId = room.getDepartmentId();
        return new RoomDTO(
                room.getId(), room.getRoomCode(), room.getRoomName(), room.getCampus(), room.getBuilding(),
                room.getFloor(), room.getRoomType(), departmentId, departmentId == null ? null : names.get(departmentId),
                room.getCapacity(), room.getStatus(), room.getStatusReason(),
                room.getCreatedAt().atOffset(BEIJING), room.getUpdatedAt().atOffset(BEIJING));
    }

    private OpeningTimeDTO toOpeningTime(RoomOpeningTime slot) {
        return new OpeningTimeDTO(
                slot.getId(), slot.getRoomId(), slot.getWeekday(), slot.getOpenTime(), slot.getCloseTime(),
                slot.getIsEnabled(), slot.getCreatedAt().atOffset(BEIJING), slot.getUpdatedAt().atOffset(BEIJING));
    }
}
