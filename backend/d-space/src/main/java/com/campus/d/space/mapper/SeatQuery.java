package com.campus.d.space.mapper;

import com.campus.d.space.domain.ResourceStatus;

public record SeatQuery(
        Boolean hasFixedSocket, Boolean hasTrackSocket, ResourceStatus status, String seatNo, int page, int size) {

    public long offset() {
        return (page - 1L) * size;
    }
}
