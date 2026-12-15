package com.campus.m3;

import jakarta.validation.constraints.*;
import java.util.List;

public final class RepairContracts {
    private RepairContracts() {}

    public enum Category { ELECTRIC, LIGHTING, FURNITURE, NETWORK, HVAC, OTHER }
    public enum Status { PENDING_DISPATCH, ASSIGNED, STARTING, PROCESSING, PENDING_ACCEPTANCE, COMPLETED, CANCELLED }
    public enum Stage { REPORT, RESULT }

    public record Report(@Positive long roomId, @Positive Long seatId, @NotNull Category category,
                         @NotBlank @Size(max = 100) String title, @NotBlank @Size(max = 200) String locationDetail,
                         @NotBlank @Size(max = 4000) String description, @NotBlank @Size(max = 200) String contact,
                         @NotBlank @Size(max = 64) String requestId,
                         @Size(max = 5) List<@Positive Long> attachmentIds) {}
    public record Assign(@Positive long workerId, @NotBlank @Size(max = 500) String note) {}
    public record Note(@NotBlank @Size(max = 500) String note) {}
    public record Completion(@NotBlank @Size(max = 500) String result,
                             @Size(max = 5) List<@Positive Long> attachmentIds) {}
    public record Acceptance(@NotNull Boolean passed, @Size(max = 500) String note) {}
    public record Acceptor(@Positive long acceptorId, @NotBlank @Size(max = 500) String reason) {}
    public record Cancellation(@NotBlank @Size(max = 500) String reason) {}
    public record Evaluation(@Min(1) @Max(5) int score, @Size(max = 500) String comment) {}
}
