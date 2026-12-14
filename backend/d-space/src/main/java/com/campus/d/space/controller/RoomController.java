package com.campus.d.space.controller;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.RoomType;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.dto.CreateRoomRequest;
import com.campus.d.space.dto.RoomDTO;
import com.campus.d.space.dto.RoomDetailDTO;
import com.campus.d.space.dto.UpdateRoomRequest;
import com.campus.d.space.dto.UpdateResourceStatusRequest;
import com.campus.d.space.mapper.RoomQuery;
import com.campus.d.space.service.RoomService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rooms")
public class RoomController {

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @PostMapping
    public ResponseEntity<RoomDTO> create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody CreateRoomRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roomService.create(authorization, request));
    }

    @PatchMapping("/{roomId}/status")
    public RoomDTO updateStatus(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestBody JsonNode body) {
        checkRoomId(roomId);
        return roomService.updateStatus(authorization, roomId, UpdateResourceStatusRequest.parse(body));
    }

    @PutMapping("/{roomId}")
    public RoomDTO update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @Valid @RequestBody UpdateRoomRequest request) {
        checkRoomId(roomId);
        return roomService.update(authorization, roomId, request);
    }

    @GetMapping
    public PageResponse<RoomDTO> list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) String building,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) RoomType roomType,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) ResourceStatus status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "PUBLIC") ViewMode viewMode,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 1) {
            throw ApiException.validation("page", "页码必须大于 0");
        }
        if (size < 1 || size > 100) {
            throw ApiException.validation("size", "每页数量必须在 1-100 之间");
        }
        checkLength("campus", campus, 50);
        checkLength("building", building, 50);
        checkLength("keyword", keyword, 100);
        var query = new RoomQuery(campus, building, floor, roomType, departmentId, status, keyword, page, size);
        return roomService.list(authorization, viewMode, query);
    }

    @GetMapping("/{roomId}")
    public RoomDetailDTO get(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable Long roomId,
            @RequestParam(defaultValue = "PUBLIC") ViewMode viewMode) {
        checkRoomId(roomId);
        return roomService.get(authorization, viewMode, roomId);
    }

    private void checkRoomId(Long roomId) {
        if (roomId < 1) {
            throw ApiException.validation("roomId", "空间 ID 必须大于 0");
        }
    }

    private void checkLength(String field, String value, int limit) {
        if (value != null && value.codePointCount(0, value.length()) > limit) {
            throw ApiException.validation(field, "长度不能超过 " + limit + " 个字符");
        }
    }
}
