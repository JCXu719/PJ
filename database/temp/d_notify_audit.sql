-- Group 3: shared notification and operation audit (D-N and D-A).
-- User, department, room and business IDs are logical references.
CREATE TABLE d_notification (
    id BIGINT NOT NULL AUTO_INCREMENT,
    request_key VARCHAR(100) NOT NULL,
    source_module VARCHAR(8) NOT NULL,
    business_type VARCHAR(32) NOT NULL,
    business_id VARCHAR(64) NOT NULL,
    receiver_id BIGINT NOT NULL,
    room_id BIGINT NULL,
    department_id BIGINT NULL,
    notification_type VARCHAR(64) NOT NULL,
    channel VARCHAR(16) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    error_message VARCHAR(255) NULL,
    sent_at DATETIME NULL,
    retry_count INT NOT NULL DEFAULT 0,
    last_retry_at DATETIME NULL,
    last_retry_by BIGINT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_d_notification_request (source_module, request_key, receiver_id),
    KEY idx_d_notification_business (source_module, business_type, business_id),
    KEY idx_d_notification_status_time (status, created_at),
    KEY idx_d_notification_receiver_time (receiver_id, created_at),
    KEY idx_d_notification_room_time (room_id, created_at),
    KEY idx_d_notification_department_time (department_id, created_at),
    CONSTRAINT chk_d_notification_source CHECK (source_module IN ('M1', 'M2', 'M3', 'D')),
    CONSTRAINT chk_d_notification_business CHECK (
        business_type IN ('RESERVATION', 'APPLICATION', 'REPAIR_ORDER', 'ROOM', 'SEAT', 'USER', 'NOTIFICATION')
    ),
    CONSTRAINT chk_d_notification_channel CHECK (channel = 'EMAIL'),
    CONSTRAINT chk_d_notification_status CHECK (
        (status = 'PENDING' AND sent_at IS NULL)
        OR (status = 'SENT' AND sent_at IS NOT NULL AND error_message IS NULL)
        OR (status = 'FAILED' AND sent_at IS NULL AND NULLIF(TRIM(error_message), '') IS NOT NULL)
    ),
    CONSTRAINT chk_d_notification_retry CHECK (
        (retry_count = 0 AND last_retry_at IS NULL AND last_retry_by IS NULL)
        OR (retry_count > 0 AND source_module IN ('M2', 'M3')
            AND last_retry_at IS NOT NULL AND last_retry_by IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE d_audit_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    request_key VARCHAR(100) NOT NULL,
    source_module VARCHAR(8) NOT NULL,
    operator_id BIGINT NULL,
    business_type VARCHAR(32) NOT NULL,
    business_id VARCHAR(64) NULL,
    room_id BIGINT NULL,
    department_id BIGINT NULL,
    action VARCHAR(50) NOT NULL,
    before_status VARCHAR(32) NULL,
    after_status VARCHAR(32) NULL,
    detail VARCHAR(1000) NULL,
    result VARCHAR(16) NOT NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_d_audit_log_request (source_module, request_key),
    KEY idx_d_audit_log_business_time (source_module, business_type, business_id, created_at),
    KEY idx_d_audit_log_operator_time (operator_id, created_at),
    KEY idx_d_audit_log_room_time (room_id, created_at),
    KEY idx_d_audit_log_department_time (department_id, created_at),
    CONSTRAINT chk_d_audit_log_source CHECK (source_module IN ('M1', 'M2', 'M3', 'D')),
    CONSTRAINT chk_d_audit_log_business CHECK (
        business_type IN ('RESERVATION', 'APPLICATION', 'REPAIR_ORDER', 'ROOM', 'SEAT', 'USER', 'NOTIFICATION')
    ),
    CONSTRAINT chk_d_audit_log_result CHECK (
        (result = 'SUCCESS' AND business_id IS NOT NULL)
        OR (result IN ('FAILURE', 'DENIED') AND (after_status IS NULL OR (after_status <=> before_status))
            AND NULLIF(TRIM(detail), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
