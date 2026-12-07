-- Group 3: M3 property repair (M3-001 to M3-011).
-- User and space IDs, M1 restrictions and D receipts are logical references.
CREATE TABLE m3_repair_order (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(32) NOT NULL,
    reporter_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    seat_id BIGINT NULL,
    title VARCHAR(100) NOT NULL,
    category VARCHAR(32) NOT NULL,
    location_detail VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    contact_cipher VARCHAR(1000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    assignee_id BIGINT NULL,
    acceptor_id BIGINT NOT NULL,
    phase VARCHAR(16) NULL,
    phase_seq INT NOT NULL DEFAULT 1,
    phase_started_at DATETIME(3) NULL,
    deadline_at DATETIME(3) NULL,
    dispatch_sla_minutes INT NOT NULL DEFAULT 1440,
    repair_sla_minutes INT NOT NULL DEFAULT 2880,
    acceptance_sla_minutes INT NOT NULL DEFAULT 1440,
    policy_version VARCHAR(32) NOT NULL,
    request_id VARCHAR(64) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    resource_revision BIGINT NOT NULL DEFAULT 0,
    resource_status VARCHAR(24) NOT NULL,
    started_at DATETIME(3) NULL,
    submitted_at DATETIME(3) NULL,
    completed_at DATETIME(3) NULL,
    cancelled_at DATETIME(3) NULL,
    cancelled_by BIGINT NULL,
    cancel_reason VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_order_no (order_no),
    UNIQUE KEY uk_m3_order_request (reporter_id, request_id),
    KEY idx_m3_order_reporter_time (reporter_id, created_at),
    KEY idx_m3_order_assignee_status (assignee_id, status),
    KEY idx_m3_order_acceptor_status (acceptor_id, status),
    KEY idx_m3_order_room_status (room_id, status),
    KEY idx_m3_order_status_deadline (status, deadline_at),
    CONSTRAINT chk_m3_order_content CHECK (
        TRIM(title) <> '' AND TRIM(description) <> ''
    ),
    CONSTRAINT chk_m3_order_category CHECK (
        category IN ('ELECTRIC', 'LIGHTING', 'FURNITURE', 'NETWORK', 'HVAC', 'OTHER')
    ),
    CONSTRAINT chk_m3_order_assignee CHECK (
        (assignee_id IS NOT NULL OR status IN ('PENDING_DISPATCH', 'CANCELLED'))
        AND (assignee_id IS NULL OR assignee_id <> acceptor_id)
    ),
    CONSTRAINT chk_m3_order_phase CHECK (
        ((status = 'PENDING_DISPATCH' AND (phase <=> 'DISPATCH'))
            OR (status IN ('ASSIGNED', 'STARTING', 'PROCESSING') AND (phase <=> 'REPAIR'))
            OR (status = 'PENDING_ACCEPTANCE' AND (phase <=> 'ACCEPTANCE'))
            OR (status IN ('COMPLETED', 'CANCELLED') AND phase IS NULL))
        AND ((phase IS NULL AND deadline_at IS NULL)
            OR (phase IS NOT NULL AND phase_started_at IS NOT NULL
                AND deadline_at IS NOT NULL AND deadline_at > phase_started_at))
    ),
    CONSTRAINT chk_m3_order_sla CHECK (
        phase_seq >= 1 AND dispatch_sla_minutes > 0 AND repair_sla_minutes > 0
        AND acceptance_sla_minutes > 0
    ),
    CONSTRAINT chk_m3_order_versions CHECK (version >= 0 AND resource_revision >= 0),
    CONSTRAINT chk_m3_order_resource_status CHECK (
        resource_status IN ('NONE', 'BLOCK_PENDING', 'BLOCKED', 'RELEASE_PENDING', 'RELEASED', 'FAILED')
    ),
    CONSTRAINT chk_m3_order_completion CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL)),
    CONSTRAINT chk_m3_order_cancellation CHECK (
        (status = 'CANCELLED' AND cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL
            AND NULLIF(TRIM(cancel_reason), '') IS NOT NULL)
        OR (status <> 'CANCELLED' AND cancelled_at IS NULL AND cancelled_by IS NULL AND cancel_reason IS NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE m3_repair_attachment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NULL,
    uploader_id BIGINT NOT NULL,
    stage VARCHAR(16) NOT NULL,
    storage_key VARCHAR(255) NOT NULL,
    mime_type VARCHAR(64) NOT NULL,
    file_size BIGINT NOT NULL,
    sha256 CHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    expires_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL,
    bound_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_attachment_storage (storage_key),
    KEY idx_m3_attachment_order_stage_time (order_id, stage, created_at),
    KEY idx_m3_attachment_status_expiry (status, expires_at),
    CONSTRAINT fk_m3_attachment_order FOREIGN KEY (order_id) REFERENCES m3_repair_order (id),
    CONSTRAINT chk_m3_attachment_stage CHECK (stage IN ('REPORT', 'RESULT')),
    CONSTRAINT chk_m3_attachment_media CHECK (
        file_size > 0 AND mime_type IN ('image/jpeg', 'image/png', 'image/webp')
    ),
    CONSTRAINT chk_m3_attachment_status CHECK (
        (status = 'TEMP' AND order_id IS NULL AND expires_at IS NOT NULL AND bound_at IS NULL)
        OR (status = 'BOUND' AND order_id IS NOT NULL AND bound_at IS NOT NULL)
        OR status = 'REMOVED'
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE m3_repair_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    business_change_id VARCHAR(64) NOT NULL,
    operator_type VARCHAR(16) NOT NULL,
    operator_id BIGINT NULL,
    action VARCHAR(32) NOT NULL,
    from_status VARCHAR(32) NULL,
    to_status VARCHAR(32) NOT NULL,
    from_assignee_id BIGINT NULL,
    to_assignee_id BIGINT NULL,
    phase_seq INT NOT NULL,
    business_version INT NOT NULL,
    detail TEXT NULL,
    request_id VARCHAR(64) NULL,
    trace_id VARCHAR(64) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_log_change (business_change_id),
    KEY idx_m3_log_order_time (order_id, created_at, id),
    KEY idx_m3_log_trace (trace_id),
    CONSTRAINT fk_m3_log_order FOREIGN KEY (order_id) REFERENCES m3_repair_order (id),
    CONSTRAINT chk_m3_log_operator CHECK (
        (operator_type = 'USER' AND operator_id IS NOT NULL)
        OR (operator_type = 'SYSTEM' AND operator_id IS NULL)
    ),
    CONSTRAINT chk_m3_log_action CHECK (
        action IN ('CREATE', 'ASSIGN', 'REASSIGN', 'START_REQUEST', 'START', 'PROGRESS',
            'SUBMIT_RESULT', 'ACCEPT', 'REWORK', 'CANCEL', 'ESCALATE', 'CHANGE_ACCEPTOR', 'RESOURCE_SYNC')
        AND ((action = 'CREATE') = (from_status IS NULL))
        AND (action NOT IN ('SUBMIT_RESULT', 'ACCEPT', 'REWORK', 'CANCEL', 'REASSIGN', 'CHANGE_ACCEPTOR')
            OR NULLIF(TRIM(detail), '') IS NOT NULL)
    ),
    CONSTRAINT chk_m3_log_status CHECK (
        (from_status IS NULL OR from_status IN ('PENDING_DISPATCH', 'ASSIGNED', 'STARTING', 'PROCESSING',
            'PENDING_ACCEPTANCE', 'COMPLETED', 'CANCELLED'))
        AND to_status IN ('PENDING_DISPATCH', 'ASSIGNED', 'STARTING', 'PROCESSING', 'PENDING_ACCEPTANCE',
            'COMPLETED', 'CANCELLED')
    ),
    CONSTRAINT chk_m3_log_versions CHECK (phase_seq >= 1 AND business_version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- The service checks order completion and the reporter in the scoring transaction.
CREATE TABLE m3_repair_evaluation (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    reporter_id BIGINT NOT NULL,
    score TINYINT NOT NULL,
    comment VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_evaluation_order (order_id),
    KEY idx_m3_evaluation_reporter_time (reporter_id, created_at),
    CONSTRAINT fk_m3_evaluation_order FOREIGN KEY (order_id) REFERENCES m3_repair_order (id),
    CONSTRAINT chk_m3_evaluation_score CHECK (score BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- The service locks the order and checks the current phase and deadline before escalation.
CREATE TABLE m3_repair_escalation (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    phase VARCHAR(16) NOT NULL,
    phase_seq INT NOT NULL,
    level TINYINT NOT NULL DEFAULT 1,
    deadline_snapshot DATETIME(3) NOT NULL,
    recipient_ids JSON NOT NULL,
    reason VARCHAR(500) NOT NULL,
    business_change_id VARCHAR(64) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_escalation_level (order_id, phase_seq, level),
    KEY idx_m3_escalation_order_time (order_id, created_at),
    KEY idx_m3_escalation_phase_time (phase, created_at),
    CONSTRAINT fk_m3_escalation_order FOREIGN KEY (order_id) REFERENCES m3_repair_order (id),
    CONSTRAINT chk_m3_escalation_phase CHECK (
        phase IN ('DISPATCH', 'REPAIR', 'ACCEPTANCE') AND phase_seq >= 1 AND level = 1
    ),
    CONSTRAINT chk_m3_escalation_recipients CHECK (
        JSON_TYPE(recipient_ids) = 'ARRAY' AND JSON_LENGTH(recipient_ids) > 0
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE m3_resource_sync (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    resource_revision BIGINT NOT NULL,
    desired_state VARCHAR(16) NOT NULL,
    room_id BIGINT NOT NULL,
    effective_at DATETIME(3) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    payload JSON NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME(3) NULL,
    lease_until DATETIME(3) NULL,
    last_error VARCHAR(500) NULL,
    remote_reference VARCHAR(100) NULL,
    remote_version BIGINT NULL,
    confirmed_at DATETIME(3) NULL,
    trace_id VARCHAR(64) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_sync_order_revision (order_id, resource_revision),
    UNIQUE KEY uk_m3_sync_idempotency (idempotency_key),
    KEY idx_m3_sync_status_retry (status, next_retry_at),
    KEY idx_m3_sync_status_lease (status, lease_until),
    CONSTRAINT fk_m3_sync_order FOREIGN KEY (order_id) REFERENCES m3_repair_order (id),
    CONSTRAINT chk_m3_sync_target CHECK (resource_revision > 0 AND desired_state IN ('BLOCK', 'RELEASE')),
    CONSTRAINT chk_m3_sync_versions CHECK (retry_count >= 0 AND version >= 0),
    CONSTRAINT chk_m3_sync_status CHECK (
        status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'OBSOLETE')
        AND (status <> 'RUNNING' OR lease_until IS NOT NULL)
        AND (status <> 'SUCCEEDED' OR confirmed_at IS NOT NULL)
        AND (status <> 'FAILED' OR NULLIF(TRIM(last_error), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- Write the outbox within the workflow transaction. ACCEPTED records durable receipt by D.
CREATE TABLE m3_event_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id VARCHAR(64) NOT NULL,
    business_change_id VARCHAR(64) NOT NULL,
    order_id BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    target_service VARCHAR(16) NOT NULL,
    business_version INT NOT NULL,
    payload JSON NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME(3) NULL,
    lease_until DATETIME(3) NULL,
    last_error VARCHAR(500) NULL,
    receipt_id BIGINT NULL,
    trace_id VARCHAR(64) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m3_outbox_event (event_id),
    UNIQUE KEY uk_m3_outbox_change (business_change_id, target_service, event_type),
    KEY idx_m3_outbox_status_retry (status, next_retry_at),
    KEY idx_m3_outbox_status_lease (status, lease_until),
    KEY idx_m3_outbox_order_time (order_id, created_at),
    CONSTRAINT fk_m3_outbox_order FOREIGN KEY (order_id) REFERENCES m3_repair_order (id),
    CONSTRAINT chk_m3_outbox_target CHECK (target_service IN ('NOTIFICATION', 'AUDIT')),
    CONSTRAINT chk_m3_outbox_versions CHECK (retry_count >= 0 AND business_version >= 0),
    CONSTRAINT chk_m3_outbox_status CHECK (
        status IN ('PENDING', 'SENDING', 'ACCEPTED', 'FAILED')
        AND (status <> 'SENDING' OR lease_until IS NOT NULL)
        AND (status <> 'ACCEPTED' OR receipt_id IS NOT NULL)
        AND (status <> 'FAILED' OR NULLIF(TRIM(last_error), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
