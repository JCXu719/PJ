package com.campus.d.space.mapper;

import com.campus.d.space.domain.RoomOpeningTime;
import com.campus.d.space.dto.OpeningTimeSlotInput;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RoomOpeningTimeMapper {

    RoomOpeningTime findById(@Param("id") Long id);

    List<RoomOpeningTime> findByRoomId(@Param("roomId") Long roomId);

    List<RoomOpeningTime> search(
            @Param("roomId") Long roomId, @Param("weekday") Integer weekday, @Param("enabled") Boolean enabled);

    int deleteByRoomId(@Param("roomId") Long roomId);

    int insertSlots(@Param("roomId") Long roomId, @Param("slots") List<OpeningTimeSlotInput> slots);
}
