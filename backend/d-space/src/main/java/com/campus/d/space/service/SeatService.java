package com.campus.d.space.service;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.Seat;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.SeatDTO;
import com.campus.d.space.dto.SeatDetailDTO;
import com.campus.d.space.dto.SeatInput;
import com.campus.d.space.dto.SeatListData;
import com.campus.d.space.dto.UpdateResourceStatusRequest;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomScope;
import com.campus.d.space.mapper.SeatMapper;
import com.campus.d.space.mapper.SeatQuery;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SeatService {

    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);

    private final RbacClient rbac;
    private final RoomMapper rooms;
    private final SeatMapper seats;
    private final Optional<SpaceAuditPort> audit;
    private final Optional<SpaceReservationPort> reservations;
    private final TransactionTemplate readOnly;
    private final TransactionTemplate write;

    public SeatService(RbacClient rbac, RoomMapper rooms, SeatMapper seats,
            PlatformTransactionManager transactions, Optional<SpaceAuditPort> audit,
            Optional<SpaceReservationPort> reservations) {
        this.reservations = reservations;
        this.rbac = rbac;
        this.rooms = rooms;
        this.seats = seats;
        this.audit = audit;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
        this.write = new TransactionTemplate(transactions);
    }

    public PageResponse<SeatDTO> list(String authorization, ViewMode mode, Long roomId, SeatQuery query) {
        RoomScope scope = RoomAccess.scope(rbac.me(authorization), mode);
        return readOnly.execute(tx -> {
            requireRoom(scope, rooms.findById(roomId));
            var items = seats.search(roomId, query).stream().map(this::toSeat).toList();
            return new PageResponse<>(items, query.page(), query.size(), seats.count(roomId, query));
        });
    }

    public SeatDetailDTO get(String authorization, ViewMode mode, Long seatId) {
        RoomScope scope = RoomAccess.scope(rbac.me(authorization), mode);
        return readOnly.execute(tx -> {
            Seat seat = requireSeat(seats.findById(seatId));
            Room room = requireRoom(scope, rooms.findById(seat.getRoomId()));
            return detail(seat, room);
        });
    }

    // 仅供服务间鉴权后的内部入口使用，两个基础状态独立返回。
    public SeatDetailDTO getInternalSeatSnapshot(Long seatId) {
        return readOnly.execute(tx -> {
            Seat seat = requireSeat(seats.findById(seatId));
            Room room = rooms.findById(seat.getRoomId());
            if (room == null) {
                throw ApiException.notFound("SEAT_NOT_FOUND", "未找到指定的座位记录");
            }
            return detail(seat, room);
        });
    }

    private SeatDetailDTO detail(Seat seat, Room room) {
        SeatDTO dto = toSeat(seat);
        return new SeatDetailDTO(dto.id(), dto.roomId(), dto.seatNo(), dto.hasFixedSocket(),
                dto.hasTrackSocket(), dto.status(), dto.statusReason(), dto.createdAt(), dto.updatedAt(),
                room.getRoomCode(), room.getRoomName(), room.getStatus(), room.getDepartmentId());
    }

    public SeatDTO create(String authorization, Long roomId, SeatInput item) {
        return register(authorization, roomId, List.of(item), false).get(0);
    }

    public SeatListData batch(String authorization, Long roomId, List<SeatInput> items) {
        return new SeatListData(register(authorization, roomId, items, true));
    }

    private List<SeatDTO> register(String authorization, Long roomId, List<SeatInput> items, boolean batch) {
        var viewer = rbac.me(authorization);
        RoomScope scope = RoomAccess.scope(viewer, ViewMode.ADMIN);
        if (items.isEmpty() || items.size() > 200) {
            throw ApiException.validation("seats", "座位数量必须为 1～200");
        }
        List<String> numbers = items.stream().map(SeatInput::seatNo).toList();
        return write.execute(tx -> {
            Room room = requireRoom(scope, rooms.findByIdForUpdate(roomId));
            if (room.getStatus() == ResourceStatus.RETIRED) {
                throw ApiException.conflict("ROOM_RETIRED", "已注销空间不能登记座位");
            }
            // V1 utf8mb4_0900_bin 区分大小写和尾随空格，保留原始编号。
            if (new HashSet<>(numbers).size() != numbers.size()
                    || !seats.findByNumbers(roomId, numbers).isEmpty()) {
                throw duplicate();
            }
            SpaceAuditPort port = audit.orElseThrow(SpaceAuditPort::unavailable);
            try {
                if (seats.insertSeats(roomId, items) != items.size()) {
                    throw new IllegalStateException("座位登记数量不一致");
                }
            } catch (DuplicateKeyException ex) {
                throw duplicate();
            }
            // 按唯一键回读实际 ID，不假设自增 ID 连续，也不依赖数据库返回顺序。
            var saved = seats.findByNumbers(roomId, numbers).stream()
                    .collect(Collectors.toMap(Seat::getSeatNo, Function.identity()));
            if (saved.size() != numbers.size() || !saved.keySet().containsAll(numbers)) {
                throw new IllegalStateException("座位登记回读不完整");
            }
            var result = numbers.stream().map(saved::get).map(this::toSeat).toList();
            // 整批记录一条空间审计，完整座位追溯格式待团队确认。
            if (batch) {
                record(port, viewer.id(), room, "ROOM", roomId, "BATCH_CREATE_SEATS",
                        room.getStatus(), room.getStatus(), "批量登记座位 " + result.size() + " 个");
            } else {
                SeatDTO seat = result.get(0);
                record(port, viewer.id(), room, "SEAT", seat.id(), "CREATE_SEAT", null, seat.status(), "登记座位");
            }
            return result;
        });
    }

    public SeatDTO updateStatus(String authorization, Long seatId, UpdateResourceStatusRequest request) {
        var viewer = rbac.me(authorization);
        RoomScope scope = RoomAccess.statusScope(viewer, request.status());
        Long roomId = requireSeat(seats.findById(seatId)).getRoomId();
        return write.execute(tx -> {
            Room room = requireRoom(scope, rooms.findByIdForUpdate(roomId));
            Seat current = lockSeat(seatId, roomId);
            ResourceStatus before = current.getStatus();
            if (before == request.status()) {
                return toSeat(current);
            }
            if (before == ResourceStatus.RETIRED) {
                throw retired();
            }
            SpaceAuditPort port = audit.orElseThrow(SpaceAuditPort::unavailable);
            SpaceReservationPort.requireReady(reservations, roomId, seatId, before, request.status());
            if (seats.updateStatus(seatId, roomId, before, request.status(), request.storedReason()) != 1) {
                throw ApiException.conflict("SEAT_STATUS_CONFLICT", "座位状态已变化，请刷新后重试");
            }
            SeatDTO saved = toSeat(requireSeat(seats.findById(seatId)));
            record(port, viewer.id(), room, "SEAT", seatId, "UPDATE_SEAT_STATUS", before, saved.status(),
                    request.reason());
            return saved;
        });
    }

    private Seat lockSeat(Long seatId, Long roomId) {
        Seat current = requireSeat(seats.findByIdForUpdate(seatId));
        if (!roomId.equals(current.getRoomId())) {
            throw ApiException.forbidden();
        }
        return current;
    }

    public SeatDTO update(String authorization, Long seatId, SeatInput item) {
        var viewer = rbac.me(authorization);
        RoomScope scope = RoomAccess.scope(viewer, ViewMode.ADMIN);
        // 仅定位父空间，不加锁。所有写操作先锁空间，再锁座位并复核归属。
        Long roomId = requireSeat(seats.findById(seatId)).getRoomId();
        return write.execute(tx -> {
            Room room = requireRoom(scope, rooms.findByIdForUpdate(roomId));
            Seat current = lockSeat(seatId, roomId);
            if (current.getStatus() == ResourceStatus.RETIRED) {
                throw retired();
            }
            if (seats.findByNumbers(roomId, List.of(item.seatNo())).stream()
                    .anyMatch(other -> !seatId.equals(other.getId()))) {
                throw duplicate();
            }
            SpaceAuditPort port = audit.orElseThrow(SpaceAuditPort::unavailable);
            try {
                if (seats.update(seatId, roomId, item) != 1) {
                    throw retired();
                }
            } catch (DuplicateKeyException ex) {
                throw duplicate();
            }
            SeatDTO saved = toSeat(requireSeat(seats.findById(seatId)));
            record(port, viewer.id(), room, "SEAT", seatId, "UPDATE_SEAT", current.getStatus(), saved.status(),
                    "修改座位编号及插座属性");
            return saved;
        });
    }

    private Room requireRoom(RoomScope scope, Room room) {
        if (room == null) {
            throw ApiException.notFound("ROOM_NOT_FOUND", "未找到指定的空间记录");
        }
        if (!RoomAccess.canRead(scope, room)) {
            throw ApiException.forbidden();
        }
        return room;
    }

    private Seat requireSeat(Seat seat) {
        if (seat == null) {
            throw ApiException.notFound("SEAT_NOT_FOUND", "未找到指定的座位记录");
        }
        return seat;
    }

    private SeatDTO toSeat(Seat seat) {
        return new SeatDTO(seat.getId(), seat.getRoomId(), seat.getSeatNo(),
                seat.getHasFixedSocket(), seat.getHasTrackSocket(), seat.getStatus(), seat.getStatusReason(),
                seat.getCreatedAt().atOffset(BEIJING), seat.getUpdatedAt().atOffset(BEIJING));
    }

    private void record(SpaceAuditPort port, long operatorId, Room room, String type, long id, String action,
            ResourceStatus before, ResourceStatus after, String detail) {
        var event = new SpaceAuditPort.Event(UUID.randomUUID().toString(), "D", type, Long.toString(id),
                room.getId(), room.getDepartmentId(), operatorId, action, before == null ? null : before.name(),
                after.name(), detail, "SUCCESS", OffsetDateTime.now(BEIJING));
        SpaceAuditPort.requireReceipt(port, event);
    }

    private static ApiException retired() {
        return ApiException.conflict("SEAT_RETIRED", "已注销座位禁止修改");
    }

    private static ApiException duplicate() {
        return ApiException.conflict("SEAT_NO_DUPLICATE", "空间内座位编号已存在");
    }
}
