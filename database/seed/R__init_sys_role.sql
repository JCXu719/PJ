-- =============================================================================
-- R__init_sys_role.sql
-- 预置系统统一的 7 种角色（稳定基础数据，可重复迁移）
-- 依据：docs/database-design/common-layer/rbac-auth-table-design.md
--
-- 幂等约定：
--   固定 id 1~7，便于测试、文档与 m2_approval_rule_step.approver_role_id 引用；
--   使用 INSERT IGNORE，已存在的主键或 role_code 不会被覆盖，也不会报错。
--   本脚本只做插入，不删除、不更新已有角色。
-- =============================================================================

INSERT IGNORE INTO sys_role (id, role_code, role_name) VALUES
    (1, 'STUDENT',             '学生'),
    (2, 'TEACHER',             '教师'),
    (3, 'DEPARTMENT_APPROVER', '院系审批员'),
    (4, 'CLASSROOM_ADMIN',     '教室管理员'),
    (5, 'OPERATION_ADMIN',     '运营管理员'),
    (6, 'MAINTENANCE_WORKER',  '维修人员'),
    (7, 'SUPER_ADMIN',         '超级管理员');
