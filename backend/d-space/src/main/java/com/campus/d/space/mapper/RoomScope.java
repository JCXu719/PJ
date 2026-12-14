package com.campus.d.space.mapper;

import java.util.Set;

/** 服务端已核定的查询范围，不能由请求的 viewMode 或筛选参数直接构造。 */
public record RoomScope(Kind kind, Long departmentId, Set<Long> roomIds) {

    public enum Kind {
        PUBLIC,
        ROOM_IDS,
        ALL
    }

    public RoomScope {
        roomIds = roomIds == null ? Set.of() : Set.copyOf(roomIds);
    }
}
