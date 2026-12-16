package com.campus.d.space.dto;

import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.RoomType;
import java.time.OffsetDateTime;
import java.util.List;

public record RoomDetailDTO(
        Long id,
        String roomCode,
        String roomName,
        String campus,
        String building,
        Integer floor,
        RoomType roomType,
        Long departmentId,
        String departmentName,
        Integer capacity,
        ResourceStatus status,
        String statusReason,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        SeatSummaryDTO seatSummary,
        List<OpeningTimeDTO> openingTimes) {
}
