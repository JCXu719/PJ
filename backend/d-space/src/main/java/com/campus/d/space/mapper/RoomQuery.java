package com.campus.d.space.mapper;

import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.RoomType;

public record RoomQuery(
        String campus,
        String building,
        Integer floor,
        RoomType roomType,
        Long departmentId,
        ResourceStatus status,
        String keyword,
        int page,
        int size) {

    public RoomQuery {
        if (page < 1 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Invalid room pagination");
        }
    }

    public long offset() {
        return (page - 1L) * size;
    }
}
