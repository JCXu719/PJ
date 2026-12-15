-- Serialize one notification event, including disjoint recipient sets.
CREATE TABLE d_notification_submission (
    source_module VARCHAR(8) NOT NULL,
    request_key VARCHAR(100) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    PRIMARY KEY (source_module, request_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
