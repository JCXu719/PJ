package com.campus.d.space.dto;

import com.campus.d.space.domain.ResourceStatus;
import java.time.OffsetDateTime;

public record SeatDTO(
        Long id,
        Long roomId,
        String seatNo,
        boolean hasFixedSocket,
        boolean hasTrackSocket,
        ResourceStatus status,
        String statusReason,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
