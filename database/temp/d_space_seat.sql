-- Group 1 (M1): shared space and seat master data (D-S-001 to D-S-010).
-- Department ID is a logical reference to sys_department.id.
-- Status represents only base master-data state (NORMAL/DISABLED/RETIRED),
-- never overwriting M1/M2/M3 business occupancies or maintenance constraints.
CREATE TABLE d_room (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键，空间唯一标识，对应各模块使用的 room_id',
    room_code VARCHAR(32) NOT NULL COMMENT '空间编号，全系统唯一',
    room_name VARCHAR(100) NOT NULL COMMENT '空间名称，例如第一教学楼 A101',
    campus VARCHAR(50) NOT NULL COMMENT '所属校区',
    building VARCHAR(50) NULL COMMENT '所属楼宇或区域',
    floor SMALLINT NULL COMMENT '所在楼层，不适用时为空',
    room_type VARCHAR(20) NOT NULL COMMENT '空间类型：CLASSROOM/LIBRARY_STUDY/OTHER_STUDY',
    department_id BIGINT NULL COMMENT '所属院系标识，逻辑关联 sys_department.id；为空表示学校统一管理',
    capacity INT NOT NULL COMMENT '空间核定可容纳人数，必须大于 0，供 M2 校验申请人数',
    status VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '基础状态：NORMAL/DISABLED/RETIRED',
    status_reason VARCHAR(255) NULL COMMENT '停用或注销原因',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_d_room_code (room_code),
    KEY idx_d_room_location (campus, building, floor),
    KEY idx_d_room_department_status (department_id, status),
    KEY idx_d_room_type_status (room_type, status),
    CONSTRAINT chk_d_room_text CHECK (
        TRIM(room_code) <> '' AND TRIM(room_name) <> '' AND TRIM(campus) <> ''
    ),
    CONSTRAINT chk_d_room_type CHECK (
        room_type IN ('CLASSROOM', 'LIBRARY_STUDY', 'OTHER_STUDY')
    ),
    CONSTRAINT chk_d_room_capacity CHECK (capacity > 0),
    CONSTRAINT chk_d_room_status CHECK (
        (status = 'NORMAL' AND status_reason IS NULL)
        OR (status IN ('DISABLED', 'RETIRED') AND NULLIF(TRIM(status_reason), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='空间与自习室表';

-- The service prevents adding seats to a RETIRED room and blocks re-parenting seats with existing reservations.
CREATE TABLE d_seat (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键，座位唯一标识，对应 M1 使用的 seat_id',
    room_id BIGINT NOT NULL COMMENT '所属空间，关联 d_room.id',
    seat_no VARCHAR(32) NOT NULL COMMENT '空间内的座位展示编号，例如 001',
    has_fixed_socket BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否靠近固定插座，默认否',
    has_track_socket BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否靠近移动导轨插座，默认否',
    status VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '基础状态：NORMAL/DISABLED/RETIRED',
    status_reason VARCHAR(255) NULL COMMENT '停用或注销原因',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_d_seat_room_no (room_id, seat_no),
    KEY idx_d_seat_room_status (room_id, status),
    KEY idx_d_seat_room_sockets (room_id, has_fixed_socket, has_track_socket),
    CONSTRAINT fk_d_seat_room FOREIGN KEY (room_id) REFERENCES d_room (id),
    CONSTRAINT chk_d_seat_no CHECK (TRIM(seat_no) <> ''),
    CONSTRAINT chk_d_seat_sockets CHECK (
        has_fixed_socket IN (0, 1) AND has_track_socket IN (0, 1)
    ),
    CONSTRAINT chk_d_seat_status CHECK (
        (status = 'NORMAL' AND status_reason IS NULL)
        OR (status IN ('DISABLED', 'RETIRED') AND NULLIF(TRIM(status_reason), '') IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='座位表';

-- The service enforces non-overlapping enabled opening intervals for the same (room_id, weekday).
CREATE TABLE d_room_opening_time (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    room_id BIGINT NOT NULL COMMENT '所属空间，关联 d_room.id',
    weekday SMALLINT NOT NULL COMMENT '星期，1 表示周一，7 表示周日',
    open_time TIME NOT NULL COMMENT '该时段的开放开始时间',
    close_time TIME NOT NULL COMMENT '该时段的开放结束时间',
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '该开放时段是否启用，默认是',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_d_room_opening_slot (room_id, weekday, open_time, close_time),
    KEY idx_d_room_opening_room_day_enabled (room_id, weekday, is_enabled),
    CONSTRAINT fk_d_room_opening_room FOREIGN KEY (room_id) REFERENCES d_room (id),
    CONSTRAINT chk_d_room_opening_weekday CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT chk_d_room_opening_time CHECK (close_time > open_time),
    CONSTRAINT chk_d_room_opening_enabled CHECK (is_enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='空间开放时间表';
