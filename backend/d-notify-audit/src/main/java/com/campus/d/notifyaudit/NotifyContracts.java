package com.campus.d.notifyaudit;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

public final class NotifyContracts {
    private NotifyContracts() {}

    public record Notification(
            @NotBlank @Size(max = 100) String requestKey,
            @NotNull Source sourceModule, @NotNull Business businessType,
            @NotBlank @Size(max = 64) String businessId,
            @Positive Long roomId, @Positive Long departmentId,
            @NotEmpty List<@NotNull @Positive Long> receiverIds,
            @NotBlank @Size(max = 64) String notificationType,
            @NotBlank @Size(max = 1000) String content) {}

    public record Audit(
            @NotBlank @Size(max = 100) String requestKey,
            @NotNull Source sourceModule, @NotNull Business businessType,
            @Size(max = 64) String businessId, @Positive Long roomId, @Positive Long departmentId,
            @Positive Long operatorId, @NotBlank @Size(max = 50) String action,
            @Size(max = 32) String beforeStatus, @Size(max = 32) String afterStatus,
            @Size(max = 1000) String detail, @NotNull Result result, @NotNull OffsetDateTime occurredAt) {}

    public enum Source { M1, M2, M3, D }
    public enum Business { RESERVATION, APPLICATION, REPAIR_ORDER, ROOM, SEAT, USER, NOTIFICATION, APPROVAL_RULE }
    public enum Result { SUCCESS, FAILURE, DENIED }
    public enum State { PENDING, SENT, FAILED }

    public record NotificationReceipt(long receiptId, List<Long> notificationIds) {}
    public record AuditReceipt(long receiptId) {}
    public record AuditWrite(AuditReceipt receipt, boolean created) {}
    public record RetryReceipt(long notificationId, int retryCount) {}

    public record Filter(Source sourceModule, Business businessType, String businessId, Long roomId,
                         Long departmentId, Long receiverId, Long operatorId, String status, String result,
                         OffsetDateTime createdFrom, OffsetDateTime createdTo, int page, int size) {}
}
