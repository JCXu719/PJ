package com.campus.m3;

import static com.campus.m3.RepairContracts.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
class RepairController {
    private final RepairStore store;
    private final RepairService service;
    private final RepairAttachments attachments;

    RepairController(RepairStore store, RepairService service, RepairAttachments attachments) {
        this.store = store;
        this.service = service;
        this.attachments = attachments;
    }

    @GetMapping("/repair-orders")
    Object list(@RequestParam(defaultValue = "visible") String view, @RequestParam(required = false) Status status,
                @RequestParam(required = false) Long roomId, @RequestParam(required = false) Long workerId,
                @RequestParam(defaultValue = "1") @Min(1) int page,
                @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return store.orders(CurrentUser.get(), view, status, roomId, workerId, page, size)
                .stream().map(order -> store.view(order, false)).toList();
    }

    @GetMapping("/repair-orders/{id}")
    ResponseEntity<?> detail(@PathVariable @Positive long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.detail(CurrentUser.get(), id));
    }

    @PostMapping("/repair-orders")
    Object report(@Valid @RequestBody Report report) {
        return service.report(CurrentUser.get(), report);
    }

    @PostMapping("/repair-orders/{id}/assign")
    Object assign(@PathVariable @Positive long id, @Valid @RequestBody Assign request) {
        return service.assign(CurrentUser.get(), id, request);
    }

    @PostMapping("/repair-orders/{id}/start")
    Object start(@PathVariable @Positive long id) {
        return service.start(CurrentUser.get(), id);
    }

    @PostMapping("/repair-orders/{id}/progress")
    Object progress(@PathVariable @Positive long id, @Valid @RequestBody Note request) {
        return service.progress(CurrentUser.get(), id, request);
    }

    @PostMapping("/repair-orders/{id}/complete")
    Object complete(@PathVariable @Positive long id, @Valid @RequestBody Completion request) {
        return service.complete(CurrentUser.get(), id, request);
    }

    @PostMapping("/repair-orders/{id}/acceptance")
    Object accept(@PathVariable @Positive long id, @Valid @RequestBody Acceptance request) {
        return service.accept(CurrentUser.get(), id, request);
    }

    @PostMapping("/repair-orders/{id}/acceptor")
    Object designate(@PathVariable @Positive long id, @Valid @RequestBody Acceptor request) {
        return service.designate(CurrentUser.get(), id, request);
    }

    @PostMapping("/repair-orders/{id}/cancel")
    Object cancel(@PathVariable @Positive long id, @Valid @RequestBody Cancellation request) {
        return service.cancel(CurrentUser.get(), id, request);
    }

    @PostMapping("/repair-orders/{id}/evaluation")
    Object evaluate(@PathVariable @Positive long id, @Valid @RequestBody Evaluation request) {
        return service.evaluate(CurrentUser.get(), id, request);
    }

    @GetMapping("/repair-workers")
    Object workers() {
        if (!RepairStore.isAdmin(CurrentUser.get())) {
            throw ApiException.forbidden();
        }
        return store.accounts().withRole("MAINTENANCE_WORKER").stream()
                .map(a -> Map.of("id", a.id(), "realName", a.name())).toList();
    }

    @GetMapping("/repair-rooms")
    Object rooms() {
        return store.spaces().rooms();
    }

    @GetMapping("/repair-rooms/{id}/seats")
    Object seats(@PathVariable @Positive long id) {
        var room = store.spaces().room(id);
        if (room == null || "RETIRED".equals(room.status())) {
            throw ApiException.notFound("REPAIR_ROOM_NOT_FOUND", "空间不存在");
        }
        return store.spaces().seats(id);
    }

    @PostMapping(value = "/repair-attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Object upload(@RequestParam Stage stage, @RequestParam MultipartFile file) {
        return Map.of("id", attachments.upload(CurrentUser.get(), stage, file));
    }

    @GetMapping("/repair-orders/{id}/attachments/{attachmentId}")
    ResponseEntity<?> download(@PathVariable @Positive long id, @PathVariable @Positive long attachmentId) {
        var download = attachments.download(CurrentUser.get(), id, attachmentId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(download.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .header("X-Content-Type-Options", "nosniff")
                .body(download.file());
    }
}
