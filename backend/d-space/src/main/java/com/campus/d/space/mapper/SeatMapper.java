package com.campus.d.space.mapper;

import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Seat;
import com.campus.d.space.dto.SeatInput;
import com.campus.d.space.dto.SeatSummaryDTO;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SeatMapper {

    Seat findById(@Param("id") Long id);

    List<Seat> findByRoomId(@Param("roomId") Long roomId);

    SeatSummaryDTO summarizeByRoomId(@Param("roomId") Long roomId);

    List<Seat> search(@Param("roomId") Long roomId, @Param("query") SeatQuery query);

    long count(@Param("roomId") Long roomId, @Param("query") SeatQuery query);

    Seat findByIdForUpdate(@Param("id") Long id);

    List<Seat> findByNumbers(@Param("roomId") Long roomId, @Param("numbers") List<String> numbers);

    int insertSeats(@Param("roomId") Long roomId, @Param("items") List<SeatInput> items);

    int update(@Param("id") Long id, @Param("roomId") Long roomId, @Param("item") SeatInput item);

    int updateStatus(@Param("id") Long id, @Param("roomId") Long roomId, @Param("before") ResourceStatus before,
            @Param("status") ResourceStatus status, @Param("reason") String reason);
}
