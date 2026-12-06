-- Group 1 (M1): study seat reservation module (M1-001 to M1-015).
-- User, room and seat IDs are logical references to D common-layer tables (sys_user, d_room, d_seat).
-- Cross-module foreign keys are intentionally omitted; intra-module foreign keys forbid cascade deletion.
CREATE TABLE m1_reservation (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键，预约唯一标识',
    request_key VARCHAR(64) NOT NULL COMMENT '请求唯一标识，用于防止重复提交生成多条预约',
    student_id BIGINT NOT NULL COMMENT '学生标识，逻辑关联 sys_user.id',
    room_id BIGINT NOT NULL COMMENT '自习室标识，逻辑关联 d_room.id',
    seat_id BIGINT NOT NULL COMMENT '座位标识，逻辑关联 d_seat.id',
    start_time DATETIME NOT NULL COMMENT '预约开始时间',
    end_time DATETIME NOT NULL COMMENT '预约结束时间',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING_CHECKIN' COMMENT '预约状态：PENDING_CHECKIN/CHECKED_IN/COMPLETED/CANCELLED',
    checked_in_at DATETIME NULL COMMENT '实际签到时间，未签到时为空',
    cancel_reason VARCHAR(32) NULL COMMENT '取消原因代码',
    cancel_remark VARCHAR(255) NULL COMMENT '取消原因补充说明，管理员取消时填写',
    cancelled_at DATETIME NULL COMMENT '取消时间',
    cancelled_by BIGINT NULL COMMENT '取消操作人，逻辑关联 sys_user.id；系统自动取消时可为空',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_m1_reservation_request_key (request_key),
    KEY idx_m1_reservation_student_start (student_id, start_time),
    KEY idx_m1_reservation_status_start (status, start_time),
    KEY idx_m1_reservation_student_cancel (student_id, cancel_reason, cancelled_at),
    KEY idx_m1_reservation_room_time (room_id, start_time, end_time),
    KEY idx_m1_reservation_seat_status_time (seat_id, status, start_time, end_time),
    CONSTRAINT chk_m1_reservation_request_key CHECK (TRIM(request_key) <> ''),
    CONSTRAINT chk_m1_reservation_time CHECK (end_time > start_time),
    CONSTRAINT chk_m1_reservation_status CHECK (
        status IN ('PENDING_CHECKIN', 'CHECKED_IN', 'COMPLETED', 'CANCELLED')
    ),
    CONSTRAINT chk_m1_reservation_checkin CHECK (
        (status = 'PENDING_CHECKIN' AND checked_in_at IS NULL)
        OR (status IN ('CHECKED_IN', 'COMPLETED') AND checked_in_at IS NOT NULL)
        OR status = 'CANCELLED'
    ),
    CONSTRAINT chk_m1_reservation_cancel CHECK (
        (status = 'CANCELLED'
            AND cancel_reason IN (
                'STUDENT_CANCEL', 'NO_SHOW', 'ROOM_BOOKING',
                'MAINTENANCE', 'ROOM_DISABLED', 'ADMIN_CANCEL', 'SYSTEM_ERROR'
            )
            AND cancelled_at IS NOT NULL
            AND (cancel_reason <> 'STUDENT_CANCEL' OR cancelled_by IS NOT NULL)
            AND (cancel_reason <> 'ADMIN_CANCEL'
                OR (cancelled_by IS NOT NULL AND NULLIF(TRIM(cancel_remark), '') IS NOT NULL)))
        OR (status <> 'CANCELLED'
            AND cancel_reason IS NULL
            AND cancel_remark IS NULL
            AND cancelled_at IS NULL
            AND cancelled_by IS NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='座位预约表';

-- Codes are auto-generated hourly per room; CHAR(6) preserves leading zeros.
CREATE TABLE m1_room_checkin_code (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    room_id BIGINT NOT NULL COMMENT '自习室标识，逻辑关联 d_room.id',
    valid_from DATETIME NOT NULL COMMENT '签到码有效开始时间（按小时生效）',
    code_value CHAR(6) NOT NULL COMMENT '6 位数字签到码，保留开头的零',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_m1_checkin_code_room_valid (room_id, valid_from),
    CONSTRAINT chk_m1_checkin_code_value CHECK (
        CHAR_LENGTH(code_value) = 6
        AND SUBSTRING(code_value, 1, 1) BETWEEN '0' AND '9'
        AND SUBSTRING(code_value, 2, 1) BETWEEN '0' AND '9'
        AND SUBSTRING(code_value, 3, 1) BETWEEN '0' AND '9'
        AND SUBSTRING(code_value, 4, 1) BETWEEN '0' AND '9'
        AND SUBSTRING(code_value, 5, 1) BETWEEN '0' AND '9'
        AND SUBSTRING(code_value, 6, 1) BETWEEN '0' AND '9'
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='教室签到码表';

-- Unified occupancy and restriction ledger across M1 reservations, M2 classroom bookings and M3 repairs.
-- Time intervals are half-open [start_time, end_time); end_time NULL means open-ended maintenance block.
-- source_version guards idempotency and out-of-order cross-module requests; RELEASED tombstones are retained.
CREATE TABLE m1_seat_constraint (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    room_id BIGINT NOT NULL COMMENT '受影响的自习室，逻辑关联 d_room.id',
    seat_id BIGINT NULL COMMENT '指定座位，逻辑关联 d_seat.id；为空表示影响该教室全部座位',
    source_module VARCHAR(8) NOT NULL COMMENT '来源模块：M1/M2/M3',
    source_id VARCHAR(64) NOT NULL COMMENT '来源业务编号：预约、整教室申请或维修工单编号',
    source_version BIGINT NOT NULL DEFAULT 1 COMMENT '最后生效的来源业务版本，默认 1',
    start_time DATETIME NOT NULL COMMENT '占用或限制的开始时间',
    end_time DATETIME NULL COMMENT '结束时间；维修结束时间未确定时为空',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE 有效、RELEASED 已解除',
    released_at DATETIME NULL COMMENT '实际解除时间',
    release_reason VARCHAR(64) NULL COMMENT '解除原因，例如预约取消、时段结束或验收通过',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_m1_seat_constraint_source (source_module, source_id),
    KEY idx_m1_seat_constraint_room_status_time (room_id, status, start_time, end_time),
    KEY idx_m1_seat_constraint_seat_status_time (seat_id, status, start_time, end_time),
    CONSTRAINT chk_m1_seat_constraint_source CHECK (
        TRIM(source_id) <> ''
        AND (
            (source_module = 'M1' AND seat_id IS NOT NULL AND end_time IS NOT NULL)
            OR (source_module = 'M2' AND seat_id IS NULL AND end_time IS NOT NULL)
            OR (source_module = 'M3' AND seat_id IS NULL)
        )
    ),
    CONSTRAINT chk_m1_seat_constraint_time CHECK (end_time IS NULL OR end_time > start_time),
    CONSTRAINT chk_m1_seat_constraint_version CHECK (source_version >= 1),
    CONSTRAINT chk_m1_seat_constraint_status CHECK (
        (status = 'ACTIVE' AND released_at IS NULL AND release_reason IS NULL)
        OR (status = 'RELEASED' AND released_at IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='座位占用与限制表';

-- Only VALID records count toward monthly cumulative no-show violations; corrections mark REVOKED.
CREATE TABLE m1_violation (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    reservation_id BIGINT NOT NULL COMMENT '关联预约，关联 m1_reservation.id',
    student_id BIGINT NOT NULL COMMENT '学生标识，逻辑关联 sys_user.id',
    violation_type VARCHAR(32) NOT NULL DEFAULT 'NO_SHOW' COMMENT '违约类型，首版为 NO_SHOW',
    occurred_at DATETIME NOT NULL COMMENT '违约发生时间，按预约开始后 15 分钟计算',
    status VARCHAR(16) NOT NULL DEFAULT 'VALID' COMMENT '状态：VALID 有效、REVOKED 已撤销',
    corrected_by BIGINT NULL COMMENT '更正操作人，逻辑关联 sys_user.id',
    corrected_at DATETIME NULL COMMENT '更正时间',
    correction_reason VARCHAR(255) NULL COMMENT '更正原因',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_m1_violation_reservation (reservation_id),
    KEY idx_m1_violation_student_status_time (student_id, status, occurred_at),
    CONSTRAINT fk_m1_violation_reservation FOREIGN KEY (reservation_id) REFERENCES m1_reservation (id),
    CONSTRAINT chk_m1_violation_type CHECK (violation_type = 'NO_SHOW'),
    CONSTRAINT chk_m1_violation_status CHECK (
        (status = 'VALID' AND corrected_by IS NULL AND corrected_at IS NULL AND correction_reason IS NULL)
        OR (status = 'REVOKED' AND corrected_by IS NOT NULL AND corrected_at IS NOT NULL
            AND NULLIF(TRIM(correction_reason), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='违约记录表';

-- Triggered once per statistical period on the 3rd event (MONTHLY_NO_SHOW: 168h, WEEKLY_CANCEL: 24h).
-- Does not disable the shared sys_user account; expires naturally at end_time.
CREATE TABLE m1_booking_restriction (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    student_id BIGINT NOT NULL COMMENT '学生标识，逻辑关联 sys_user.id',
    restriction_type VARCHAR(32) NOT NULL COMMENT '限制类型：MONTHLY_NO_SHOW/WEEKLY_CANCEL',
    period_start DATE NOT NULL COMMENT '对应自然月第一天或自然周周一',
    trigger_reservation_id BIGINT NOT NULL COMMENT '达到第 3 次时对应的预约，关联 m1_reservation.id',
    start_time DATETIME NOT NULL COMMENT '限制开始时间',
    end_time DATETIME NOT NULL COMMENT '预计恢复新预约权限的时间',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE 正常记录、REVOKED 已撤销',
    revoked_by BIGINT NULL COMMENT '撤销操作人，逻辑关联 sys_user.id',
    revoked_at DATETIME NULL COMMENT '撤销时间',
    revoke_reason VARCHAR(255) NULL COMMENT '撤销原因',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_m1_restriction_student_period (student_id, restriction_type, period_start),
    KEY idx_m1_restriction_student_status_end (student_id, status, end_time),
    KEY idx_m1_restriction_trigger_reservation (trigger_reservation_id),
    CONSTRAINT fk_m1_restriction_reservation FOREIGN KEY (trigger_reservation_id) REFERENCES m1_reservation (id),
    CONSTRAINT chk_m1_restriction_type CHECK (
        restriction_type IN ('MONTHLY_NO_SHOW', 'WEEKLY_CANCEL')
    ),
    CONSTRAINT chk_m1_restriction_time CHECK (end_time > start_time),
    CONSTRAINT chk_m1_restriction_status CHECK (
        (status = 'ACTIVE' AND revoked_by IS NULL AND revoked_at IS NULL AND revoke_reason IS NULL)
        OR (status = 'REVOKED' AND revoked_at IS NOT NULL
            AND NULLIF(TRIM(revoke_reason), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='暂停预约记录表';

-- Scheduled reminder and cancellation notification tracking for M1 (no automatic retry in v1).
-- Actual email delivery delegates to D common notification service (D-N-001).
CREATE TABLE m1_notification (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    reservation_id BIGINT NOT NULL COMMENT '关联预约，关联 m1_reservation.id',
    student_id BIGINT NOT NULL COMMENT '接收学生，逻辑关联 sys_user.id',
    notification_type VARCHAR(32) NOT NULL COMMENT '通知类型：PRE_START/NO_SHOW_REMINDER/RESERVATION_CANCELLED',
    channel VARCHAR(20) NOT NULL DEFAULT 'EMAIL' COMMENT '通知渠道，首版固定 EMAIL',
    content VARCHAR(1000) NOT NULL COMMENT '通知内容',
    scheduled_at DATETIME NOT NULL COMMENT '计划发送时间',
    sent_at DATETIME NULL COMMENT '实际成功发送时间',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING 待发送、SENT 已发送、FAILED 发送失败',
    error_message VARCHAR(255) NULL COMMENT '发送失败原因',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_m1_notification_reservation_type (reservation_id, notification_type),
    KEY idx_m1_notification_status_scheduled (status, scheduled_at),
    KEY idx_m1_notification_student_time (student_id, created_at),
    CONSTRAINT fk_m1_notification_reservation FOREIGN KEY (reservation_id) REFERENCES m1_reservation (id),
    CONSTRAINT chk_m1_notification_type CHECK (
        notification_type IN ('PRE_START', 'NO_SHOW_REMINDER', 'RESERVATION_CANCELLED')
    ),
    CONSTRAINT chk_m1_notification_channel CHECK (channel = 'EMAIL'),
    CONSTRAINT chk_m1_notification_content CHECK (TRIM(content) <> ''),
    CONSTRAINT chk_m1_notification_status CHECK (
        (status = 'PENDING' AND sent_at IS NULL)
        OR (status = 'SENT' AND sent_at IS NOT NULL AND error_message IS NULL)
        OR (status = 'FAILED' AND sent_at IS NULL AND NULLIF(TRIM(error_message), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='预约通知记录表';
