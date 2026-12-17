# D-RBAC 身份与权限（后端）开发进展

- 更新时间：2026-12-16
- 当前状态：注册登录、JWT 鉴权、个人信息、用户管理、角色分配与院系查询已实现，共 52 个单元测试；前端登录/注册/个人中心/用户与角色管理已接入真实接口。
- 相关文档：需求 [`docs/requirements/common-layer/`](../requirements/common-layer/)；表设计 [`docs/database-design/`](../database-design/)；契约 [`docs/api/common-layer-D-rbac-auth.openapi.yaml`](../api/common-layer-D-rbac-auth.openapi.yaml)；前端进展 [`docs/frontend/d-rbac.md`](../frontend/d-rbac.md)。

## 模块位置与依赖

- Maven 模块：`backend/d-rbac`，包名 `com.campus.d.rbac`。
- 依赖：`common`（统一返回、错误结构、分页、`ApiException`）。
- 负责组：M2 组（见 [`docs/decisions/02-common-layer-ownership.md`](../decisions/02-common-layer-ownership.md)）。
- 分层：`controller`、`service`、`mapper`、`domain`、`dto`、`security`、`config`，MyBatis XML 位于 `resources/mapper/`。

## 已实现接口

均以 `/api/v1` 为前缀：

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | `/auth/register` | 注册并直接返回 Token（201） | 公开 |
| POST | `/auth/login` | 登录 | 公开 |
| POST | `/auth/logout` | 退出（204），Token 写入黑名单 | 登录 |
| GET | `/auth/me` | 当前用户资料 | 登录 |
| GET | `/auth/roles` | 当前用户角色 | 登录 |
| GET | `/departments` | 院系列表 | 公开 |
| GET | `/users` | 分页查询用户（`page`、`size`、`keyword`、`roleCode`、`departmentId`） | `SUPER_ADMIN` |
| GET | `/users/{id}` | 用户详情 | 本人或 `SUPER_ADMIN` |
| PUT | `/users/{id}` | 更新资料 | 本人或 `SUPER_ADMIN` |
| DELETE | `/users/{id}` | 删除用户（204，物理删除） | `SUPER_ADMIN` |
| PUT | `/users/{id}/password` | 修改密码（204） | 本人或 `SUPER_ADMIN` |
| GET | `/users/{id}/roles` | 用户角色 | 本人或 `SUPER_ADMIN` |
| PUT | `/users/{id}/roles` | 重新分配角色 | `SUPER_ADMIN` |

## 认证与授权实现

- 注册按 `userType` 绑定默认角色、授权范围为 `GLOBAL`；学生和教师必须选择有效院系，维修人员可免填。
- 登录使用用户名 + BCrypt 密码校验，成功后签发 HS256 JWT；`sub` 为用户 id，附带 `username`、签发时间与过期时间；密钥不足 32 字节时启动失败。
- `JwtAuthFilter` 每次请求从数据库重新加载用户与角色并写入 `SecurityContext`，角色变更下一次请求立即生效；命中黑名单输出 `AUTH_TOKEN_REVOKED`，Token 无效/过期/用户不存在输出 `AUTH_TOKEN_INVALID`。
- 退出时解析 Token 写入进程内 `ConcurrentHashMap` 黑名单，重启即清空；**多实例部署前必须改为共享存储**。
- 授权校验写在 Service 层（`CurrentUser.hasRole(...)`、`requireSelfOrAdmin` 等），未使用 `@PreAuthorize`。
- 固定 7 个系统角色：`STUDENT`、`TEACHER`、`DEPARTMENT_APPROVER`、`CLASSROOM_ADMIN`、`OPERATION_ADMIN`、`MAINTENANCE_WORKER`、`SUPER_ADMIN`。
- 角色分配规则：至少保留一个角色；同一“角色 + 授权范围”不得重复；不能撤销当前登录账号自己的 `SUPER_ADMIN`；`GLOBAL` 不得填写 `scopeRefId`，`DEPARTMENT`/`ROOM` 必须填写。
- `app` 的 `SecurityConfig` 放行注册、登录、院系列表、健康检查和 `/internal/v1/*`（内部接口由 `d-notify-audit` 控制器按 token 校验）。

## 数据与配置

- 相关表：`sys_user`、`sys_role`、`sys_user_role`、`sys_department`（种子数据见 `database/seed/`）。
- 配置：`JWT_SECRET`（生产必须覆盖）、`JWT_EXPIRES_IN`（秒，默认 7200）。
- d-space 通过本机回环 HTTP 调用 `/api/v1/auth/me`、`/api/v1/departments` 获取身份和院系信息。

## 测试与验证

- 52 个单元测试（JUnit 5 + Mockito），覆盖 JWT、过滤器、Service 与 Controller；CI 执行 `mvn -B -f backend/pom.xml verify`。
- 集成测试尚未纳入 CI，相关接口可通过契约和本地联调验证。

## 待办与缺口

- 令牌黑名单为单实例内存，重启失效，多实例部署前需替换为共享存储。
- 授权规则分散在 Service 中，缺少统一注解或拦截机制，新增接口容易漏校验。
- 未捕获运行时异常仍可能走 Spring 默认错误响应，与统一错误契约不完全一致。
- 后端接口集成测试尚未纳入 CI。
