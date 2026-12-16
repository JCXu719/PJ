package com.campus.d.space.controller;

import com.campus.common.exception.ApiException;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.OpeningTimeListData;
import com.campus.d.space.dto.ReplaceOpeningTimesRequest;
import com.campus.d.space.service.OpeningTimeService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rooms/{roomId}/opening-times")
public class OpeningTimeController {

    private final OpeningTimeService service;

    public OpeningTimeController(OpeningTimeService service) {
        this.service = service;
    }

    @GetMapping
    public OpeningTimeListData list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestParam(required = false) Integer weekday,
            @RequestParam(required = false) String isEnabled,
            @RequestParam(defaultValue = "PUBLIC") ViewMode viewMode) {
        checkRoomId(roomId);
        if (weekday != null && (weekday < 1 || weekday > 7)) {
            throw ApiException.validation("weekday", "星期必须在 1～7 之间");
        }
        Boolean enabled = null;
        if (isEnabled != null) {
            enabled = switch (isEnabled) {
                case "true" -> true;
                case "false" -> false;
                default -> throw ApiException.validation("isEnabled", "启用标记必须是布尔值");
            };
        }
        return service.list(authorization, viewMode, roomId, weekday, enabled);
    }

    @PutMapping
    public OpeningTimeListData replace(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestBody JsonNode body) {
        checkRoomId(roomId);
        return service.replace(authorization, roomId, ReplaceOpeningTimesRequest.parse(body));
    }

    private void checkRoomId(Long roomId) {
        if (roomId < 1) {
            throw ApiException.validation("roomId", "空间 ID 必须大于 0");
        }
    }
}
