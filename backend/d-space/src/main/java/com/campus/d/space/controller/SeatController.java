package com.campus.d.space.controller;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.SeatDTO;
import com.campus.d.space.dto.SeatDetailDTO;
import com.campus.d.space.dto.SeatInput;
import com.campus.d.space.dto.SeatListData;
import com.campus.d.space.dto.UpdateResourceStatusRequest;
import com.campus.d.space.mapper.SeatQuery;
import com.campus.d.space.service.SeatService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class SeatController {

    private final SeatService service;

    public SeatController(SeatService service) {
        this.service = service;
    }

    @GetMapping("/rooms/{roomId}/seats")
    public PageResponse<SeatDTO> list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestParam(required = false) String hasFixedSocket,
            @RequestParam(required = false) String hasTrackSocket,
            @RequestParam(required = false) ResourceStatus status,
            @RequestParam(required = false) String seatNo,
            @RequestParam(defaultValue = "PUBLIC") ViewMode viewMode,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        checkId("roomId", roomId);
        if (page < 1) {
            throw ApiException.validation("page", "页码必须大于 0");
        }
        if (size < 1 || size > 100) {
            throw ApiException.validation("size", "每页数量必须在 1-100 之间");
        }
        if (seatNo != null && seatNo.codePointCount(0, seatNo.length()) > 32) {
            throw ApiException.validation("seatNo", "座位编号不能超过 32 个字符");
        }
        var query = new SeatQuery(socket("hasFixedSocket", hasFixedSocket),
                socket("hasTrackSocket", hasTrackSocket), status, seatNo, page, size);
        return service.list(authorization, viewMode, roomId, query);
    }

    @GetMapping("/seats/{seatId}")
    public SeatDetailDTO get(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long seatId,
            @RequestParam(defaultValue = "PUBLIC") ViewMode viewMode) {
        checkId("seatId", seatId);
        return service.get(authorization, viewMode, seatId);
    }

    @PostMapping("/rooms/{roomId}/seats")
    @ResponseStatus(HttpStatus.CREATED)
    public SeatDTO create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestBody JsonNode body) {
        checkId("roomId", roomId);
        return service.create(authorization, roomId, SeatInput.create(body));
    }

    @PostMapping("/rooms/{roomId}/seats/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public SeatListData batch(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestBody JsonNode body) {
        checkId("roomId", roomId);
        return service.batch(authorization, roomId, SeatInput.batch(body));
    }

    @PatchMapping("/seats/{seatId}/status")
    public SeatDTO updateStatus(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long seatId,
            @RequestBody JsonNode body) {
        checkId("seatId", seatId);
        return service.updateStatus(authorization, seatId, UpdateResourceStatusRequest.parse(body));
    }

    @PutMapping("/seats/{seatId}")
    public SeatDTO update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long seatId,
            @RequestBody JsonNode body) {
        checkId("seatId", seatId);
        return service.update(authorization, seatId, SeatInput.update(body));
    }

    private void checkId(String field, Long id) {
        if (id < 1) {
            throw ApiException.validation(field, "资源 ID 必须大于 0");
        }
    }

    private Boolean socket(String field, String value) {
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw ApiException.validation(field, "插座标记必须是布尔值");
        };
    }
}
