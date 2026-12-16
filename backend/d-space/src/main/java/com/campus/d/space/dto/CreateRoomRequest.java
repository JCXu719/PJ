package com.campus.d.space.dto;

import com.campus.d.space.domain.RoomType;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateRoomRequest(
        @NotBlank @Size(max = 32) String roomCode,
        @NotBlank @Size(max = 100) String roomName,
        @NotBlank @Size(max = 50) String campus,
        @Size(max = 50) String building,
        @Min(-10) @Max(200) Integer floor,
        @NotNull RoomType roomType,
        @Positive Long departmentId,
        @NotNull @Positive Integer capacity) implements RoomFields {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CreateRoomRequest parse(JsonNode body) {
        RoomFields.checkShape(body, false);
        return new CreateRoomRequest(
                body.path("roomCode").textValue(), body.path("roomName").textValue(),
                body.path("campus").textValue(), body.path("building").textValue(),
                body.hasNonNull("floor") ? body.get("floor").intValue() : null,
                RoomType.valueOf(body.path("roomType").textValue()),
                body.hasNonNull("departmentId") ? body.get("departmentId").longValue() : null,
                body.hasNonNull("capacity") ? body.get("capacity").intValue() : null);
    }
}
