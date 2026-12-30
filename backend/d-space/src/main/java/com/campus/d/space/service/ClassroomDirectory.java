package com.campus.d.space.service;

import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.RoomType;
import com.campus.d.space.mapper.RoomMapper;
import com.campus.d.space.mapper.RoomQuery;
import com.campus.d.space.mapper.RoomScope;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Internal M2 lookup. Department is resolved from the authenticated teacher, never a request filter. */
@Service
public class ClassroomDirectory {
    private final RoomMapper rooms;

    public ClassroomDirectory(RoomMapper rooms) {
        this.rooms = rooms;
    }

    /** Hold the classroom row until the caller commits its availability check and occupation. */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockForReservation(long roomId) {
        if (rooms.findByIdForUpdate(roomId) == null) {
            throw new IllegalStateException("教室不存在");
        }
    }

    public record Entry(long id, String name, String campus, String building, int capacity) {}

    public List<Entry> search(long department, String campus, String building, int page) {
        var scope = new RoomScope(RoomScope.Kind.PUBLIC, department, Set.of());
        var query = new RoomQuery(campus, building, null, RoomType.CLASSROOM, null,
                ResourceStatus.NORMAL, null, page, 100);
        return rooms.search(query, scope).stream().map(room -> new Entry(room.getId(), room.getRoomName(),
                room.getCampus(), room.getBuilding(), room.getCapacity())).toList();
    }
}
