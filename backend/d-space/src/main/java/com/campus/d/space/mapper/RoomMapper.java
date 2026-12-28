package com.campus.d.space.mapper;

import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RoomMapper {

    List<Long> idsInDepartments(@Param("ids") java.util.Set<Long> ids);

    Room findById(@Param("id") Long id);

    Room findByIdForUpdate(@Param("id") Long id);

    boolean codeExists(@Param("code") String code, @Param("excludeId") Long excludeId);

    int insert(Room room);

    int update(Room room);

    List<Room> search(@Param("query") RoomQuery query, @Param("scope") RoomScope scope);

    long count(@Param("query") RoomQuery query, @Param("scope") RoomScope scope);

    int updateStatus(@Param("id") Long id, @Param("before") ResourceStatus before,
            @Param("status") ResourceStatus status, @Param("reason") String reason);
}
