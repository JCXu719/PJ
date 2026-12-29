package com.campus.m2;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.space.domain.*;
import com.campus.d.space.dto.*;
import com.campus.d.space.mapper.RoomQuery;
import com.campus.d.space.service.RoomService;
import com.campus.m1.M1ReservationService;
import java.time.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class ClassroomAvailability {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final RoomService rooms;
    private final M1ReservationService seats;

    public ClassroomAvailability(RoomService rooms, M1ReservationService seats) {
        this.rooms = rooms;
        this.seats = seats;
    }

    public record Slot(LocalDateTime start, LocalDateTime end) {
        public Slot {
            if (start == null || end == null || !start.isBefore(end) || !start.toLocalDate().equals(end.toLocalDate())
                    || !start.toLocalTime().equals(LocalTime.of(start.getHour(), 0))
                    || !end.toLocalTime().equals(LocalTime.of(end.getHour(), 0))) {
                throw ApiException.validation("endAt", "请使用北京时间同日整点，结束须晚于开始");
            }
        }

        static Slot of(OffsetDateTime start, OffsetDateTime end) {
            if (start == null || end == null) throw ApiException.validation("startAt", "请选择时段");
            return new Slot(start.atZoneSameInstant(ZONE).toLocalDateTime(), end.atZoneSameInstant(ZONE).toLocalDateTime());
        }

        void requireFuture() {
            if (!start.isAfter(LocalDateTime.now(ZONE))) throw ApiException.validation("startAt", "请选择未来时段");
        }

        boolean covered(List<OpeningTimeDTO> times) {
            if (times == null) return false;
            LocalTime cursor = start.toLocalTime();
            for (var t : times.stream().filter(t -> t.isEnabled() && t.weekday() == start.getDayOfWeek().getValue())
                    .sorted(Comparator.comparing(OpeningTimeDTO::openTime)).toList()) {
                if (t.openTime().isAfter(cursor)) return false;
                if (t.closeTime().isAfter(cursor)) cursor = t.closeTime();
                if (!cursor.isBefore(end.toLocalTime())) return true;
            }
            return false;
        }
    }

    public record Choice(String roomId, String name, String campus, String building, int capacity, boolean available) {}

    private Set<Long> blocked(Slot slot, Long room) {
        var occupied = seats.listOccupiedSeats(slot.start().toLocalDate(), slot.start().toLocalTime().toString(),
                slot.end().toLocalTime().toString(), room);
        Set<Long> ids = new HashSet<>(occupied.blockedRoomIds());
        occupied.items().forEach(item -> ids.add(item.roomId()));
        return ids;
    }

    private boolean usable(long id, Slot slot, int count, Set<Long> blocked) {
        if (blocked.contains(id)) return false;
        var room = rooms.getInternalRoomSnapshot(id);
        return room.roomType() == RoomType.CLASSROOM && room.status() == ResourceStatus.NORMAL
                && room.capacity() >= count && slot.covered(room.openingTimes());
    }

    public void requireAvailable(long id, Slot slot, int count) {
        if (!usable(id, slot, count, blocked(slot, id))) {
            throw ApiException.conflict("M2_ROOM_UNAVAILABLE", "教室容量不足、未开放或时段冲突");
        }
    }

    @GetMapping("/api/v1/classroom-availability")
    public PageResponse<Choice> search(@AuthenticationPrincipal CurrentUser user,
            @RequestHeader("Authorization") String authorization,
            @RequestParam("startAt") OffsetDateTime start, @RequestParam("endAt") OffsetDateTime end,
            @RequestParam(value="campus", required=false) String campus,
            @RequestParam(value="building", required=false) String building,
            @RequestParam(value="minCapacity", defaultValue="1") int count,
            @RequestParam(value="page", defaultValue="1") int page,
            @RequestParam(value="size", defaultValue="20") int size) {
        if (!user.hasRole("TEACHER")) throw ApiException.forbidden();
        Slot slot = Slot.of(start, end);
        slot.requireFuture();
        if (count < 1) throw ApiException.validation("minCapacity", "人数须为正整数");
        if (page < 1 || size < 1 || size > 100) throw ApiException.validation("page", "页码或每页数量无效");
        Set<Long> blocked = blocked(slot, null);
        List<Choice> results = new ArrayList<>();
        long offset = (page - 1L) * size;
        long total = 0;
        for (int number = 1; ; number++) {
            var batch = rooms.list(authorization, ViewMode.PUBLIC, new RoomQuery(campus, building, null,
                    RoomType.CLASSROOM, null, ResourceStatus.NORMAL, null, number, 100));
            for (var room : batch.items()) {
                if (room.capacity() < count || total++ < offset || results.size() >= size) continue;
                results.add(new Choice(room.id().toString(), room.roomName(), room.campus(), room.building(),
                        room.capacity(), usable(room.id(), slot, count, blocked)));
            }
            if (batch.items().isEmpty() || number * 100L >= batch.total()) break;
        }
        return new PageResponse<>(results, page, size, total);
    }
}
