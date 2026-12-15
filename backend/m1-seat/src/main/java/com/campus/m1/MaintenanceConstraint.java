package com.campus.m1;

import com.campus.common.exception.ApiException;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** M1 owns the seat restriction even when the request originates in M3. */
@Service
public class MaintenanceConstraint {
    public record Confirmation(long id, long roomId, long version, String status) {}

    private final MaintenanceConstraintMapper store;

    MaintenanceConstraint(MaintenanceConstraintMapper store) {
        this.store = store;
    }

    @Transactional
    public Confirmation apply(long orderId, long roomId, long version, boolean block, LocalDateTime timestamp) {
        String state = block ? "ACTIVE" : "RELEASED";
        var released = block ? null : timestamp;
        store.ensure(Long.toString(orderId), roomId, version, state, timestamp, released);
        var current = store.lock(Long.toString(orderId));
        if (current.roomId() != roomId || current.version() == version && !current.status().equals(state)) {
            throw ApiException.conflict("MAINTENANCE_CONFLICT", "维修限制版本与原请求不一致");
        }
        if (version > current.version()) {
            store.update(current.id(), version, state, released);
            return new Confirmation(current.id(), roomId, version, state);
        }
        return current;
    }
}

@Mapper
interface MaintenanceConstraintMapper {
    @Insert("""
        INSERT INTO m1_seat_constraint(room_id,source_module,source_id,source_version,start_time,status,released_at)
        VALUES (#{room},'M3',#{key},#{version},#{at},#{state},#{release,jdbcType=TIMESTAMP})
        ON DUPLICATE KEY UPDATE id=id
        """)
    int ensure(@Param("key") String key, @Param("room") long room, @Param("version") long version,
               @Param("state") String state, @Param("at") LocalDateTime at, @Param("release") LocalDateTime release);

    @Select("""
        SELECT id,room_id,source_version AS version,status FROM m1_seat_constraint
        WHERE source_module='M3' AND source_id=#{key} FOR UPDATE
        """)
    MaintenanceConstraint.Confirmation lock(@Param("key") String key);

    @Update("""
        UPDATE m1_seat_constraint SET source_version=#{version}, status=#{state},
            released_at=#{release,jdbcType=TIMESTAMP},
            release_reason=CASE WHEN #{state}='RELEASED' THEN 'REPAIR_ACCEPTED' ELSE NULL END
        WHERE id=#{id}
        """)
    int update(@Param("id") long id, @Param("version") long version,
               @Param("state") String state, @Param("release") LocalDateTime release);
}
