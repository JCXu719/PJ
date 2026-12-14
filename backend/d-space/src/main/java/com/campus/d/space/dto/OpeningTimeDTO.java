package com.campus.d.space.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record OpeningTimeDTO(
        Long id,
        Long roomId,
        Integer weekday,
        @JsonFormat(pattern = "HH:mm:ss") LocalTime openTime,
        @JsonFormat(pattern = "HH:mm:ss") LocalTime closeTime,
        boolean isEnabled,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
