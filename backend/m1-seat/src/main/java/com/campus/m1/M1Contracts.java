package com.campus.m1;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

public final class M1Contracts {

    public static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);

    private M1Contracts() {
    }

    public enum ViewMode {
        SELF, ADMIN
    }

    public record CreateReservationRequest(
            @NotNull @Positive Long roomId,
            @NotNull @Positive Long seatId,
            @NotNull LocalDate date,
            @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):00$", message = "开始时间必须为整点 HH:00") String start,
            @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):00$", message = "结束时间必须为整点 HH:00") String end,
            @Size(max = 64) String requestKey) {
    }

    public record CancelReservationRequest(@Size(max = 255) String reason) {
    }

    public record AdminCancelRequest(@NotBlank(message = "取消原因不能为空") @Size(max = 255) String reason) {
    }

    public record CheckinRequest(
            @NotBlank @Pattern(regexp = "^\\d{6}$", message = "签到码必须为 6 位数字") String code) {
    }

    public record CorrectViolationRequest(@NotBlank(message = "更正原因不能为空") @Size(max = 255) String reason) {
    }

    public record ReservationRow(
            long id,
            String requestKey,
            long studentId,
            long roomId,
            long seatId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String status,
            LocalDateTime checkedInAt,
            String cancelReason,
            String cancelRemark,
            LocalDateTime cancelledAt,
            Long cancelledBy,
            LocalDateTime createdAt) {
    }

    public record ReservationDTO(
            long id,
            String code,
            String requestKey,
            long userId,
            String userName,
            long roomId,
            String roomName,
            String building,
            long seatId,
            String seatNo,
            String date,
            String start,
            String end,
            OffsetDateTime startTime,
            OffsetDateTime endTime,
            String status,
            String rawStatus,
            OffsetDateTime checkinAt,
            String cancelReasonCode,
            String cancelReason,
            OffsetDateTime cancelledAt,
            OffsetDateTime createdAt) {
    }

    public record OccupiedSeatItem(long roomId, long seatId, String source) {
    }

    public record OccupiedSeatsResponse(List<OccupiedSeatItem> items, List<Long> blockedRoomIds) {
    }

    public record RoomCheckinCodeDTO(
            long roomId,
            String roomName,
            String code,
            OffsetDateTime validFrom,
            OffsetDateTime validUntil) {
    }

    public record ReservationCreditDTO(
            long userId,
            int score,
            int weeklyCancels,
            int monthlyNoShows,
            boolean restricted,
            String restrictionReason,
            OffsetDateTime restrictedUntil) {
    }

    public record RoomStatRow(long roomId, long total, long checkedIn, long cancelled, long noShow) {
    }

    public record RoomStatItem(
            long roomId,
            String roomName,
            long total,
            long checkedIn,
            long cancelled,
            long noShow,
            int checkinRate) {
    }

    public record ReservationStatsResponse(String dateFrom, String dateTo, List<RoomStatItem> items) {
    }

    public record ViolationRow(
            long id,
            long reservationId,
            long studentId,
            String violationType,
            LocalDateTime occurredAt,
            String status,
            Long correctedBy,
            LocalDateTime correctedAt,
            String correctionReason,
            LocalDateTime createdAt) {
    }

    public record ViolationDTO(
            long id,
            long reservationId,
            long studentId,
            String studentName,
            String violationType,
            OffsetDateTime occurredAt,
            String status,
            Long correctedBy,
            OffsetDateTime correctedAt,
            String correctionReason,
            OffsetDateTime createdAt) {
    }

    public record RestrictionRow(
            long id,
            long studentId,
            String restrictionType,
            LocalDate periodStart,
            long triggerReservationId,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String status) {
    }

    public record ConstraintRow(
            long id,
            long roomId,
            Long seatId,
            String sourceModule,
            String sourceId,
            long sourceVersion,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String status) {
    }

    public static OffsetDateTime toOffset(LocalDateTime dt) {
        return dt == null ? null : dt.atOffset(BEIJING);
    }

    public static String displayStatus(String rawStatus, String cancelReason) {
        if ("CANCELLED".equals(rawStatus) && "NO_SHOW".equals(cancelReason)) {
            return "NO_SHOW";
        }
        return rawStatus;
    }

    public static String displayCancelReason(String cancelReason, String cancelRemark) {
        if (cancelRemark != null && !cancelRemark.isBlank()) {
            return cancelRemark;
        }
        if (cancelReason == null) {
            return null;
        }
        return switch (cancelReason) {
            case "STUDENT_CANCEL" -> "学生主动取消";
            case "NO_SHOW" -> "超时未签到自动取消";
            case "ROOM_BOOKING" -> "整教室活动占用取消";
            case "MAINTENANCE" -> "教室维修下架取消";
            case "ROOM_DISABLED" -> "管理员停用资源取消";
            case "ADMIN_CANCEL" -> "管理员代为取消";
            case "SYSTEM_ERROR" -> "系统异常取消";
            default -> cancelReason;
        };
    }
}
