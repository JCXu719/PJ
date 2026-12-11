# Seed Data

幂等种子数据使用 Flyway repeatable migration，命名格式为：

```text
R__<description>.sql
```

当前种子：

- `R__init_demo_user.sql`：7 个院系、11 个演示账号。
- `R__init_sys_role.sql`：7 个系统角色。
- `R__init_sys_user_role.sql`：11 个演示账号的角色绑定。

Flyway 按 description（即文件名去掉 `R__` 和 `.sql`）字母序执行 Repeatable 迁移。当前顺序为
`init demo user` → `init sys role` → `init sys user role`，保证角色绑定执行时用户与角色均已存在。
新增种子文件时必须显式考虑该顺序，存在外键依赖的数据不得排在被依赖数据之前。

种子只放稳定基础数据和演示账号，不放业务测试数据；必须使用固定 id 和幂等写法，保证可重复执行。
