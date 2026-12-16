package com.campus.d.space.dto;

import com.campus.d.space.domain.ResourceStatus;
import java.time.OffsetDateTime;

public record SeatDetailDTO(
        Long id,
        Long roomId,
        String seatNo,
        boolean hasFixedSocket,
        boolean hasTrackSocket,
        ResourceStatus status,
        String statusReason,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        String roomCode,
        String roomName,
        ResourceStatus roomStatus,
        Long departmentId) {
}
