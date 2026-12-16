package com.campus.d.notifyaudit;

import static com.campus.d.notifyaudit.NotifyContracts.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
class NotifyController {
    private final NotifyService service;
    private final NotifySql sql;
    private final Environment environment;

    NotifyController(NotifyService service, NotifySql sql, Environment environment) {
        this.service = service;
        this.sql = sql;
        this.environment = environment;
    }

    @PostMapping("/internal/v1/notifications")
    ResponseEntity<NotificationReceipt> submit(@RequestHeader(value = "X-Internal-Token", required = false) String token,
                                                  @Valid @RequestBody Notification request) {
        authorize(token, request.sourceModule());
        return ResponseEntity.accepted().body(service.submit(request));
    }

    @PostMapping("/internal/v1/audit-logs")
    ResponseEntity<AuditReceipt> append(@RequestHeader(value = "X-Internal-Token", required = false) String token,
                                          @Valid @RequestBody Audit request) {
        authorize(token, request.sourceModule());
        var result = service.append(request);
        return ResponseEntity.status(result.created() ? 201 : 200).body(result.receipt());
    }

    @GetMapping("/api/v1/notifications")
    Object notifications(@ModelAttribute Query query) {
        return sql.search(false, query.filter(), AdminScope.of(CurrentUser.get()), null);
    }

    @GetMapping("/api/v1/notifications/me")
    Object notificationsForUser(@ModelAttribute Query query) {
        return sql.search(false, query.filter(), null, CurrentUser.get().id());
    }

    @GetMapping("/api/v1/audit-logs")
    Object audit(@ModelAttribute Query query) {
        return sql.search(true, query.filter(), AdminScope.of(CurrentUser.get()), null);
    }

    @PostMapping("/api/v1/notifications/{notificationId}/retry")
    ResponseEntity<RetryReceipt> retry(@PathVariable @Positive long notificationId,
                                       @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 64) String key) {
        return ResponseEntity.accepted().body(service.retry(CurrentUser.get(), notificationId, key));
    }

    private void authorize(String token, Source source) {
        if (token == null || token.isBlank()) {
            throw ApiException.unauthorized("UNAUTHORIZED", "缺少服务间凭证");
        }
        boolean valid = false;
        for (Source candidate : Source.values()) {
            String configured = environment.getProperty("D_INTERNAL_" + candidate.name() + "_TOKEN", "");
            if (!configured.isBlank() && MessageDigest.isEqual(configured.getBytes(StandardCharsets.UTF_8),
                    token.getBytes(StandardCharsets.UTF_8))) {
                if (candidate == source) {
                    return;
                }
                valid = true;
            }
        }
        if (valid) {
            throw ApiException.forbidden();
        }
        throw ApiException.unauthorized("UNAUTHORIZED", "服务间凭证无效");
    }

    record Query(Source sourceModule, Business businessType, String businessId, Long roomId, Long departmentId,
                 Long receiverId, Long operatorId, State status, Result result,
                 OffsetDateTime createdFrom, OffsetDateTime createdTo, Integer page, Integer size) {
        Filter filter() {
            return new Filter(sourceModule, businessType, businessId, roomId, departmentId, receiverId, operatorId,
                    status == null ? null : status.name(), result == null ? null : result.name(),
                    createdFrom, createdTo, page == null ? 1 : page, size == null ? 20 : size);
        }
    }
}
