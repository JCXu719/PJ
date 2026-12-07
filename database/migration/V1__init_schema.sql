-- =============================================================================
-- V1 初始化全库表结构
-- 依据：docs/database-design/ 下各模块与公共层设计文档
-- 目标库：MySQL 8.0（InnoDB / utf8mb4），CHECK 约束依赖 8.0.16+
--
-- 建表顺序：
--   1. D 公共层 RBAC：sys_department -> sys_role -> sys_user -> sys_user_role
--   2. D 公共层主数据与通知审计：d_room -> d_seat -> d_room_opening_time
--      -> d_notification -> d_audit_log
--   3. M1 自习座位预约：m1_reservation 及其从表
--   4. M2 整教室预约与审批：m2_approval_rule -> ... -> m2_* 从表
--   5. M3 物业报修：m3_repair_order -> ... -> m3_* 从表
--
-- 跨模块外键均不建立（使用逻辑关联）；仅建立模块内 / 公共层内的外键。
-- 预置角色等种子数据不放此处，使用 database/seed/R__*.sql 可重复迁移。
-- =============================================================================

-- =============================================================================
-- 1. D 公共层：RBAC 身份与权限
-- =============================================================================

-- 1.1 院系信息表
CREATE TABLE sys_department (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键，院系唯一标识',
    department_code VARCHAR(50)  NOT NULL COMMENT '院系编号，全系统唯一',
    department_name VARCHAR(100) NOT NULL COMMENT '院系名称',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_department_code (department_code)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '院系信息表';

-- 1.2 角色表
CREATE TABLE sys_role (
    id        BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键，角色唯一标识',
    role_code VARCHAR(50) NOT NULL COMMENT '角色编码',
    role_name VARCHAR(50) NOT NULL COMMENT '角色名称',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (role_code)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '角色表，预置系统统一的 7 种角色';

-- 1.3 用户表
CREATE TABLE sys_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键，用户唯一标识',
    username      VARCHAR(50)  NOT NULL COMMENT '登录用户名，全系统唯一',
    password_hash VARCHAR(255) NOT NULL COMMENT '密码哈希值，不保存明文',
    user_no       VARCHAR(30)  NOT NULL COMMENT '学号或工号',
    real_name     VARCHAR(50)  NOT NULL COMMENT '用户姓名',
    phone         VARCHAR(20)  NOT NULL COMMENT '手机号，用于短信通知',
    email         VARCHAR(100) NOT NULL COMMENT '邮箱，用于邮件通知',
    department_id BIGINT       NULL COMMENT '所属院系，关联 sys_department.id；维修人员等可为空',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '信息最后更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username),
    UNIQUE KEY uk_sys_user_user_no (user_no),
    KEY idx_sys_user_department_id (department_id),
    CONSTRAINT fk_sys_user_department
        FOREIGN KEY (department_id) REFERENCES sys_department (id)
        ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户表，保存用户基本信息及登录认证信息';

-- 1.4 用户角色关联表
-- scope_ref_key 为隐藏生成列，仅用于绕开 MySQL 唯一索引对 NULL 不判重的问题，
-- 从而真正保证 (user_id, role_id, scope_type, scope_ref_id) 不重复（GLOBAL 视为 0）。
CREATE TABLE sys_user_role (
    id            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键，关联记录唯一标识',
    user_id       BIGINT      NOT NULL COMMENT '用户 ID，关联 sys_user.id',
    role_id       BIGINT      NOT NULL COMMENT '角色 ID，关联 sys_role.id',
    scope_type    VARCHAR(20) NOT NULL COMMENT '授权范围类型：GLOBAL / DEPARTMENT / ROOM',
    scope_ref_id  BIGINT      NULL COMMENT '授权范围对应的院系或教室 ID；GLOBAL 时为空',
    scope_ref_key BIGINT GENERATED ALWAYS AS (IFNULL(scope_ref_id, 0)) STORED
                  COMMENT '仅供唯一索引使用的授权范围键，GLOBAL 记为 0',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_role_scope (user_id, role_id, scope_type, scope_ref_key),
    KEY idx_sys_user_role_role_id (role_id),
    CONSTRAINT fk_sys_user_role_user
        FOREIGN KEY (user_id) REFERENCES sys_user (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_sys_user_role_role
        FOREIGN KEY (role_id) REFERENCES sys_role (id)
        ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_sys_user_role_scope_type
        CHECK (scope_type IN ('GLOBAL', 'DEPARTMENT', 'ROOM')),
    CONSTRAINT chk_sys_user_role_scope_ref
        CHECK (
            (scope_type = 'GLOBAL' AND scope_ref_id IS NULL)
            OR (scope_type IN ('DEPARTMENT', 'ROOM') AND scope_ref_id IS NOT NULL)
        )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户角色关联表，支持多角色叠加及授权范围控制';

-- =============================================================================
-- 2. D 公共层：空间与座位主数据（M1 组负责）
-- =============================================================================

-- 2.1 空间与自习室表
-- department_id 为对 sys_department.id 的逻辑关联。
-- status 仅表示基础主数据状态（NORMAL/DISABLED/RETIRED），不覆盖各模块业务占用或维修限制。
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

-- 2.2 座位表
-- 服务层需禁止向 RETIRED 空间新增座位，并阻止有既有预约的座位改挂。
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

-- 2.3 空间开放时间表
-- 服务层需保证同一 (room_id, weekday) 的启用时段互不重叠。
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

-- =============================================================================
-- 3. D 公共层：通知与操作审计（M3 组负责）
-- 用户、院系、空间和业务 ID 均为逻辑关联。
-- =============================================================================

-- 3.1 通知表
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

-- 3.2 操作审计表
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

-- =============================================================================
-- 4. M1 自习座位预约
-- 用户、空间、座位 ID 均为对 D 公共层的逻辑关联（sys_user、d_room、d_seat）。
-- 跨模块外键一律不建；模块内外键禁止级联删除。
-- =============================================================================

-- 4.1 座位预约表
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

-- 4.2 教室签到码表
-- 签到码按教室每小时自动生成；CHAR(6) 保留前导零。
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

-- 4.3 座位占用与限制表
-- M1 预约、M2 整教室占用、M3 维修下架共用的占用台账。
-- 时间区间为半开区间 [start_time, end_time)；end_time 为空表示不确定结束的维修封锁。
-- source_version 保证幂等和乱序请求；RELEASED 记录作为墓碑保留。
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

-- 4.4 违约记录表
-- 仅 VALID 记录计入自然月累计未到违约次数；更正后置为 REVOKED。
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

-- 4.5 暂停预约记录表
-- 每个统计周期内第 3 次触发（MONTHLY_NO_SHOW: 168 小时，WEEKLY_CANCEL: 24 小时）。
-- 不冻结 sys_user 账号，到期自然恢复。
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

-- 4.6 预约通知记录表
-- M1 的定时提醒与取消通知跟踪（首版不自动重试）；实际邮件投递委托 D 通知服务。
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

-- =============================================================================
-- 5. M2 整教室预约与审批
-- 公共层标识使用逻辑关联；教室占用由 M1 管理；服务端写入北京时间。
-- 审批顺序、状态迁移及并发控制由应用事务负责。
-- =============================================================================

-- 5.1 审批规则表
CREATE TABLE m2_approval_rule (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    rule_code VARCHAR(64) NOT NULL,
    rule_name VARCHAR(100) NOT NULL,
    department_id BIGINT,
    room_id BIGINT,
    approval_timeout_minutes INT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT '停用',
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    UNIQUE KEY uk_m2_rule_code (rule_code),
    KEY idx_m2_rule_match (status, room_id, department_id),
    CHECK (approval_timeout_minutes > 0),
    CHECK (status IN ('启用', '停用'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5.2 审批规则步骤表
CREATE TABLE m2_approval_rule_step (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    rule_id BIGINT NOT NULL,
    step_no INT NOT NULL,
    step_name VARCHAR(64) NOT NULL,
    approver_role_id BIGINT NOT NULL,
    scope_type VARCHAR(32) NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    UNIQUE KEY uk_m2_rule_step (rule_id, step_no),
    CONSTRAINT fk_m2_step_rule FOREIGN KEY (rule_id) REFERENCES m2_approval_rule (id),
    CHECK (step_no > 0),
    CHECK (scope_type IN ('院系', '教室'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5.3 整教室申请主表
CREATE TABLE m2_classroom_application (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_no VARCHAR(32) NOT NULL,
    applicant_id BIGINT NOT NULL,
    department_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    organization_name VARCHAR(100) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    participant_count INT NOT NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT '待审批',
    current_step_no INT,
    rule_id BIGINT NOT NULL,
    rule_version INT NOT NULL,
    deadline_at DATETIME NOT NULL,
    request_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    request_hash CHAR(64) COLLATE utf8mb4_bin NOT NULL,
    resource_status VARCHAR(16) NOT NULL DEFAULT '未占用',
    resource_revision BIGINT NOT NULL DEFAULT 0,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    approved_at DATETIME,
    closed_at DATETIME,
    close_reason VARCHAR(500),
    UNIQUE KEY uk_m2_application_no (application_no),
    UNIQUE KEY uk_m2_application_request (applicant_id, request_id),
    KEY idx_m2_application_applicant (applicant_id, created_at),
    KEY idx_m2_application_department (department_id, status, created_at),
    KEY idx_m2_application_room_time (room_id, start_at, end_at),
    KEY idx_m2_application_deadline (status, deadline_at),
    KEY idx_m2_application_end (status, end_at),
    CONSTRAINT fk_m2_application_rule FOREIGN KEY (rule_id) REFERENCES m2_approval_rule (id),
    CHECK (start_at > created_at AND end_at > start_at),
    CHECK (deadline_at >= created_at AND deadline_at <= start_at),
    CHECK (participant_count > 0),
    CHECK (purpose REGEXP '[^[:space:]]'),
    CHECK (status IN ('待审批', '资源确认中', '已批准', '已驳回', '已撤销', '超时撤销', '资源冲突', '已结束')),
    CHECK (resource_status IN ('未占用', '占用处理中', '已占用', '释放处理中', '已释放', '同步失败')),
    CHECK ((status = '待审批' AND current_step_no IS NOT NULL AND current_step_no > 0)
        OR (status <> '待审批' AND current_step_no IS NULL)),
    CHECK (status NOT IN ('已批准', '已结束') OR approved_at IS NOT NULL),
    CHECK (status NOT IN ('已驳回', '已撤销', '超时撤销', '资源冲突', '已结束') OR closed_at IS NOT NULL),
    CHECK (status NOT IN ('已驳回', '已撤销', '超时撤销', '资源冲突')
        OR (close_reason IS NOT NULL AND close_reason REGEXP '[^[:space:]]'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5.4 审批任务表
CREATE TABLE m2_approval_task (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT NOT NULL,
    step_no INT NOT NULL,
    step_name VARCHAR(64) NOT NULL,
    approver_role_id BIGINT NOT NULL,
    scope_type VARCHAR(32) NOT NULL,
    scope_ref_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    operator_id BIGINT,
    opinion VARCHAR(500),
    activated_at DATETIME,
    acted_at DATETIME,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    UNIQUE KEY uk_m2_task_step (application_id, step_no),
    UNIQUE KEY uk_m2_task_application_id (application_id, id),
    KEY idx_m2_task_inbox (status, approver_role_id, scope_type, scope_ref_id),
    CONSTRAINT fk_m2_task_application FOREIGN KEY (application_id) REFERENCES m2_classroom_application (id),
    CHECK (step_no > 0),
    CHECK (scope_type IN ('院系', '教室')),
    CHECK (status IN ('未开始', '待处理', '已通过', '已驳回', '已关闭')),
    CHECK (status <> '待处理' OR activated_at IS NOT NULL),
    CHECK ((status IN ('已通过', '已驳回') AND operator_id IS NOT NULL AND acted_at IS NOT NULL)
        OR (status NOT IN ('已通过', '已驳回') AND operator_id IS NULL AND acted_at IS NULL)),
    CHECK (status <> '已驳回' OR (opinion IS NOT NULL AND opinion REGEXP '[^[:space:]]'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5.5 申请操作日志表
CREATE TABLE m2_application_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT NOT NULL,
    task_id BIGINT,
    operator_id BIGINT,
    operator_type VARCHAR(16) NOT NULL,
    action VARCHAR(32) NOT NULL,
    from_status VARCHAR(32),
    to_status VARCHAR(32) NOT NULL,
    detail TEXT,
    request_id VARCHAR(64) COLLATE utf8mb4_bin,
    created_at DATETIME NOT NULL,
    KEY idx_m2_log_application_time (application_id, created_at),
    CONSTRAINT fk_m2_log_application FOREIGN KEY (application_id) REFERENCES m2_classroom_application (id),
    CONSTRAINT fk_m2_log_task FOREIGN KEY (application_id, task_id) REFERENCES m2_approval_task (application_id, id),
    CHECK ((operator_type = '用户' AND operator_id IS NOT NULL)
        OR (operator_type = '系统' AND operator_id IS NULL)),
    CHECK (action IN ('提交申请', '审批通过', '审批驳回', '主动撤销', '超时撤销', '占用确认', '资源冲突', '预约结束')),
    CHECK (action = '提交申请' OR from_status IS NOT NULL),
    CHECK (from_status IN ('待审批', '资源确认中', '已批准', '已驳回', '已撤销', '超时撤销', '资源冲突', '已结束')),
    CHECK (to_status IN ('待审批', '资源确认中', '已批准', '已驳回', '已撤销', '超时撤销', '资源冲突', '已结束'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5.6 教室资源同步表
CREATE TABLE m2_resource_sync (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT NOT NULL,
    resource_revision BIGINT NOT NULL,
    desired_state VARCHAR(16) NOT NULL,
    idempotency_key VARCHAR(100) COLLATE utf8mb4_bin NOT NULL,
    payload JSON NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT '待执行',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME,
    lease_until DATETIME,
    last_error VARCHAR(500),
    remote_reference VARCHAR(100),
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    UNIQUE KEY uk_m2_sync_revision (application_id, resource_revision),
    UNIQUE KEY uk_m2_sync_request (idempotency_key),
    KEY idx_m2_sync_retry (status, next_retry_at),
    KEY idx_m2_sync_lease (status, lease_until),
    CONSTRAINT fk_m2_sync_application FOREIGN KEY (application_id) REFERENCES m2_classroom_application (id),
    CHECK (desired_state IN ('占用', '释放')),
    CHECK (status IN ('待执行', '执行中', '已成功', '执行失败', '已过时')),
    CHECK (retry_count >= 0),
    CHECK (status <> '待执行' OR next_retry_at IS NOT NULL),
    CHECK (status <> '执行中' OR lease_until IS NOT NULL),
    CHECK (status <> '执行失败' OR last_error IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5.7 事件发件箱表
CREATE TABLE m2_event_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    application_id BIGINT,
    event_type VARCHAR(64) NOT NULL,
    target_service VARCHAR(16) NOT NULL,
    payload JSON NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT '待投递',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME,
    lease_until DATETIME,
    last_error VARCHAR(500),
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    UNIQUE KEY uk_m2_outbox_event (event_id),
    KEY idx_m2_outbox_retry (status, next_retry_at),
    KEY idx_m2_outbox_lease (status, lease_until),
    CONSTRAINT fk_m2_outbox_application FOREIGN KEY (application_id) REFERENCES m2_classroom_application (id),
    CHECK (event_type IN ('申请提交', '审批通过', '审批驳回', '申请批准', '主动撤销',
                      '超时撤销', '资源冲突', '资源同步异常', '预约结束', '审批规则修改')),
    CHECK (event_type = '审批规则修改' OR application_id IS NOT NULL),
    CHECK (target_service IN ('通知服务', '审计服务')),
    CHECK (status IN ('待投递', '投递中', '已接收', '投递失败')),
    CHECK (retry_count >= 0),
    CHECK (status <> '待投递' OR next_retry_at IS NOT NULL),
    CHECK (status <> '投递中' OR lease_until IS NOT NULL),
    CHECK (status <> '投递失败' OR last_error IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- =============================================================================
-- 6. M3 物业报修
-- 用户和空间 ID、M1 限制与 D 回执均为逻辑关联。
-- =============================================================================

-- 6.1 维修工单表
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

-- 6.2 报修附件表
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

-- 6.3 维修工单日志表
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

-- 6.4 维修评价表
-- 服务层在评分事务中校验工单已完成且评价人为报修人。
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

-- 6.5 超时升级记录表
-- 服务层升级前锁定工单并校验当前阶段与截止时间。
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

-- 6.6 报修资源同步表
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

-- 6.7 报修事件发件箱表
-- 与工作流事务同写；ACCEPTED 表示 D 已持久化接收回执。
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
