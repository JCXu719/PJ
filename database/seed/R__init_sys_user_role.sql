-- =============================================================================
-- R__init_sys_user_role.sql
-- 预置演示账号的角色绑定（可重复迁移）
-- 依据：frontend/src/api/mock/db.js、frontend/src/constants/roles.js
--
-- 执行顺序：Flyway 按 description 字母序执行 Repeatable 迁移，
-- 本文件 ("init sys user role") 排在 "init demo user" 和 "init sys role" 之后，
-- 保证用户与角色数据均已写入，避免外键失败。新增种子文件时不得破坏该顺序。
--
-- 幂等约定：
--   角色绑定使用固定 id；ON DUPLICATE KEY UPDATE id = id 做空更新，
--   已存在的绑定不会被覆盖，也不会因唯一索引冲突报错。
-- =============================================================================

INSERT INTO sys_user_role (id, user_id, role_id, scope_type, scope_ref_id) VALUES
    (101, 101, 1, 'GLOBAL',     NULL),
    (102, 102, 2, 'GLOBAL',     NULL),
    (103, 103, 3, 'GLOBAL',     NULL),
    (104, 104, 4, 'GLOBAL',     NULL),
    (105, 105, 5, 'GLOBAL',     NULL),
    (106, 106, 6, 'GLOBAL',     NULL),
    (107, 107, 7, 'GLOBAL',     NULL),
    (201, 201, 1, 'GLOBAL',     NULL),
    (202, 202, 2, 'GLOBAL',     NULL),
    (203, 203, 4, 'DEPARTMENT', 1),
    (204, 204, 6, 'GLOBAL',     NULL)
ON DUPLICATE KEY UPDATE id = id;
