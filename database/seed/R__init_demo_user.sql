-- =============================================================================
-- R__init_demo_user.sql
-- 预置前端演示账号及所属院系（可重复迁移）
-- 依据：frontend/src/api/mock/db.js、frontend/src/constants/roles.js
--
-- 执行顺序：Flyway 按 description 字母序执行 Repeatable 迁移，
-- 本文件 ("init demo user") 先于 "init sys role" 与 "init sys user role" 执行；
-- 角色绑定已拆分到 R__init_sys_user_role.sql，避免在角色数据写入前触发外键。
--
-- 幂等约定：
--   院系、用户均使用固定 id（与前端 mock 一致）；
--   院系使用 ON DUPLICATE KEY UPDATE id = id 做空更新，已存在的记录不会被覆盖；
--   用户使用 ON DUPLICATE KEY UPDATE 回写 phone，用于修正旧种子遗留的 10 位手机号，
--   其余字段（含 password_hash）不回写，避免覆盖用户在演示环境中的修改；
--   可重复迁移在脚本校验和变化后再次执行，结果保持一致。
--
-- 手机号必须为 11 位（^1[3-9]\d{9}$，与 RegisterRequest / UpdateUserRequest 校验一致）。
--
-- 演示密码：Demo@123（下方 password_hash 为其 BCrypt 值，仅用于演示环境）
-- 注意：本脚本包含演示账号，正式环境启用登录认证前应评估是否保留。
-- =============================================================================

-- 1. 院系（用户表 department_id 的外键依赖）
INSERT INTO sys_department (id, department_code, department_name) VALUES
    (1, 'CS',    '计算机学院'),
    (2, 'SE',    '软件工程系'),
    (3, 'LIB',   '图书馆'),
    (4, 'CLASS', '教学楼管理科'),
    (5, 'LOG',   '后勤保障部'),
    (6, 'MAINT', '物业维修中心'),
    (7, 'IT',    '信息化办公室')
ON DUPLICATE KEY UPDATE id = id;

-- 2. 演示用户（密码统一为 Demo@123）
INSERT INTO sys_user (id, username, password_hash, user_no, real_name, phone, email, department_id) VALUES
    (101, 'student01',   '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260001', '林知夏', '13800000101', 'student01@campus.edu.cn',   1),
    (102, 'teacher01',   '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260002', '陈启明', '13800000102', 'teacher01@campus.edu.cn',   2),
    (103, 'approver01',  '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260003', '周雅琴', '13800000103', 'approver01@campus.edu.cn',  1),
    (104, 'classroom01', '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260004', '何建国', '13800000104', 'classroom01@campus.edu.cn', 4),
    (105, 'ops01',       '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260005', '赵明远', '13800000105', 'ops01@campus.edu.cn',       5),
    (106, 'worker01',    '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260006', '孙立群', '13800000106', 'worker01@campus.edu.cn',    6),
    (107, 'admin01',     '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260007', '钱文博', '13800000107', 'admin01@campus.edu.cn',     7),
    (201, 'student02',   '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', '20260021', '王雨桐', '13800000221', 'student02@campus.edu.cn',   1),
    (202, 'teacher02',   '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', 'T2026002', '李思远', '13800000222', 'teacher02@campus.edu.cn',   2),
    (203, 'classroom02', '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', 'C2026002', '郑晓岚', '13800000223', 'classroom02@campus.edu.cn', 4),
    (204, 'worker02',    '$2a$10$1Isrr9UybH/qLCwMyAPV4.l2jRsYMMFiJYcj6VgAhmOxPVeZVFaSy', 'W2026002', '周强',   '13800000224', 'worker02@campus.edu.cn',    6)
ON DUPLICATE KEY UPDATE phone = VALUES(phone);
