package com.campus.d.space;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RepairSpaceDirectory {
    record Room(long id, String roomName, Long departmentId, String status) {}
    record Seat(long id, String seatNo) {}

    @Select("SELECT id,room_name,department_id,status FROM d_room WHERE id=#{id}")
    Room room(long id);

    @Select("SELECT id,room_name,department_id,status FROM d_room WHERE status <> 'RETIRED' ORDER BY room_name,id")
    List<Room> rooms();

    @Select("""
        <script>
        SELECT id FROM d_room WHERE department_id IN
        <foreach collection="departments" item="department" open="(" separator="," close=")">
            #{department}
        </foreach>
        </script>
        """)
    List<Long> roomsForDepartments(@Param("departments") List<Long> departments);

    @Select("SELECT id,seat_no FROM d_seat WHERE room_id=#{room} AND status <> 'RETIRED' ORDER BY seat_no,id")
    List<Seat> seats(long room);
}
