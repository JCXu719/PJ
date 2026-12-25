# 后端总体设计

- 状态：与 `backend/` 当前实现同步（2026-12-16）。
- 用途：帮助人类开发者与 AI 理解后端模块边界、请求链路、认证授权和数据访问方式，安全地新增接口或实现新模块。
- 相关文档：项目约束见根目录 `AGENTS.md`；业务需求见 `docs/requirements/`；表设计见 `docs/database-design/`；接口契约见 `docs/api/`；前端实现见 `docs/frontend/README.md`；各模块后端进展见 `docs/backend/<module>.md`（`m1-seat.md`、`m2-classroom.md`、`m3-repair.md`、`d-rbac.md`、`d-space.md`、`d-notify-audit.md`）。

本文只描述总体设计，不重复需求细节和接口字段。实现以已确认的需求与 OpenAPI 契约为准；模块边界、公共层职责或部署方式变化时，必须同步更新本文和相关 ADR。

## 1. 运行时架构

后端是**模块化单体**：所有业务模块编译为普通 Maven JAR，由唯一的启动模块 `app` 打包为一个 Spring Boot 进程对外提供服务，不引入网关、注册中心或消息队列。

```text
浏览器 / Nginx
      │  /api/v1/*
      ▼
┌──────────────────────────────────────────────┐
│ app（唯一 Spring Boot 进程，扫描 com.campus）│
│  ├─ common          共享返回、异常、分页      │
│  ├─ d-rbac          认证、用户、角色、院系    │
│  ├─ d-space         空间与座位主数据          │
│  ├─ d-notify-audit  通知与操作审计            │
│  ├─ m1-seat         自习座位预约              │
│  ├─ m2-classroom    整教室预约与审批          │
│  └─ m3-repair       物业报修                  │
└──────────────────────────────────────────────┘
      │ MyBatis
      ▼
   MySQL 8.0（表结构由独立 Flyway 容器迁移）
```

关键约束：

- 只有 `app` 可启动，业务模块不单独起进程。
- `common` 是共享代码库，不承载完整业务流程。
- 模块之间不得直接访问对方数据表；跨模块调用通过公开接口或受控内部接口完成。
- 对外接口统一 `/api/v1/...`，内部接口统一 `/internal/v1/...`；当前已实现的内部接口为 D 通知与审计的内部写入接口（`/internal/v1/notifications`、`/internal/v1/audit-logs`）。
- 模块化单体内的跨模块调用优先使用 Java 公开接口/服务（如 M3 调用 D 通知审计服务与 M1 维修限制服务）；d-space 通过本机回环 HTTP 调用 RBAC 获取身份视角。

## 2. 模块与依赖

| 模块 | 职责 | 当前状态 |
| --- | --- | --- |
| `common` | 统一错误结构、分页响应、业务异常与全局异常处理 | 已实现 |
| `d-rbac` | 注册登录、JWT、个人信息、用户管理、角色分配、院系查询 | 已实现并有 52 个测试 |
| `d-space` | 自习室、座位、开放时段主数据与资源状态流转 | 已实现并有 115 个测试；写接口依赖审计/预约联动端口装配 |
| `d-notify-audit` | 通知发送与重试、操作审计、内部写入与查询 | 已实现并有 4 个测试 |
| `m1-seat` | 座位查询、预约、签到、违约与历史 | 仅实现供 M3 使用的 `MaintenanceConstraint` 维修限制服务，预约主流程未实现 |
| `m2-classroom` | 教室申请、多级审批、占用与释放 | 已接入 M2-001 教师申请资格校验和 M2-004 查询 |
| `m3-repair` | 报修、派单、维修、升级、验收与评价 | 已实现并有 4 个测试 |
| `app` | 启动类、安全过滤链、健康检查、定时任务与 Mapper 扫描 | 已实现 |

Maven 依赖方向：

```text
app ──► 全部业务模块 + common
m3-repair ──► common、d-rbac、d-space、d-notify-audit、m1-seat
d-notify-audit ──► common、d-rbac
d-space ──► common（通过本机回环 HTTP 调用 RBAC /api/v1/auth/me、/api/v1/departments）
d-rbac、m1-seat、m2-classroom ──► common
```

M3 对 D 公共层的调用为模块内 Java 服务调用（共享同一应用事务），对 M1 使用维修限制服务（`com.campus.m1.MaintenanceConstraint`）；d-space 读取 d_room/d_seat 的只读接口 `RepairSpaceDirectory` 由 d-space 模块对外提供。模块之间不得通过共享表或内部类直接访问对方数据表。

## 3. 代码分层

单个业务模块（以 `d-rbac` 为例）的内部结构：

```text
backend/d-rbac/src/main/
├── java/com/campus/d/rbac/
│   ├── config/        # 模块配置：Mapper 扫描、配置属性启用
│   ├── controller/    # HTTP 入口，参数校验、组装 CurrentUser
│   ├── service/       # 业务规则、事务边界、权限校验
│   ├── mapper/        # MyBatis 接口
│   ├── domain/        # 数据库实体
│   ├── dto/           # 请求/响应 record
│   └── security/      # JWT、过滤器、当前用户、令牌黑名单
└── resources/mapper/  # MyBatis XML
```

分层约定：

- Controller 只做协议转换和基础参数校验，不写业务规则。
- Service 承载业务规则、权限判断和 `@Transactional` 边界。
- Mapper 只做 SQL 映射；复杂 SQL 写在 XML，不拼接字符串。
- DTO 使用 Java record；不要把数据库实体直接暴露给前端。
- `common` 中只放真正跨模块复用的通用类型，不放某模块的业务规则。

## 4. 请求处理链路

```text
HTTP 请求
  → Spring Security 过滤链
      → JwtAuthFilter（解析 Token、重载用户与角色、写入 SecurityContext）
      → 未认证/无权限：AuthenticationEntryPoint / AccessDeniedHandler 输出标准错误
  → Controller
  → Service（业务规则 + 权限校验 + 事务）
  → Mapper（XML）→ MySQL
  → JSON 响应
异常：ApiException / 参数校验异常 → GlobalExceptionHandler → 标准错误 JSON
```

放行规则（`SecurityConfig`）：

- 无需登录：`POST /api/v1/auth/register`、`POST /api/v1/auth/login`、`GET /api/v1/departments`、`/api/v1/health`、`/actuator/health`、`/actuator/info`、`/error`。
- 内部接口：`POST /internal/v1/notifications`、`POST /internal/v1/audit-logs` 在 Security 层放行，由 `NotifyController` 校验 `X-Internal-Token`（按来源模块匹配 `D_INTERNAL_M1_TOKEN`、`D_INTERNAL_M2_TOKEN`、`D_INTERNAL_M3_TOKEN`、`D_INTERNAL_D_TOKEN`，使用常量时间比较），凭证缺失/无效返回 401，来源不匹配返回 403。
- 其余接口一律要求登录。
- 会话无状态，禁用 CSRF、表单登录和 HTTP Basic。

`JwtAuthFilter` 的行为：

1. 无 `Authorization: Bearer` 头或 Token 为空：直接放行，由后续授权规则决定是否 401。
2. 命中黑名单：标记 `AUTH_TOKEN_REVOKED`。
3. Token 无效或过期：标记 `AUTH_TOKEN_INVALID`。
4. 用户不存在：标记 `AUTH_TOKEN_INVALID`。
5. 校验通过：每次请求从数据库重新加载用户与角色，构造 `CurrentUser` 放入 SecurityContext。

因此角色变更在下一次请求立即生效，无需等待 Token 过期。

## 5. 认证与授权

### 5.1 认证

- 注册：创建 `sys_user`，按 `userType` 绑定默认角色，授权范围为 `GLOBAL`；学生和教师必须选择有效院系，维修人员可免填。
- 登录：用户名 + BCrypt 密码校验，成功后签发 JWT。
- JWT：HS256，`sub` 为用户 id，附带 `username`、签发时间与过期时间；密钥长度不足 32 字节时启动失败。
- 退出：解析 Token 并写入进程内黑名单，接口返回 204；无效或过期 Token 静默忽略。
- 令牌黑名单保存在单实例内存（`ConcurrentHashMap`），重启即清空；**多实例部署前必须改为共享存储**。

### 5.2 授权

授权判断目前写在 Service 层，通过 `CurrentUser.hasRole(...)` 和 `requireSelfOrAdmin` 等方法实现，未使用 `@PreAuthorize` 注解。新增接口必须显式调用相应校验，不能依赖路由层统一拦截。

当前规则：

| 场景 | 规则 |
| --- | --- |
| 用户列表、删除用户、为他人改密、分配角色 | 仅 `SUPER_ADMIN` |
| 查看/更新用户、查看角色 | 本人或 `SUPER_ADMIN` |
| 分配角色 | 至少保留一个角色；同一“角色 + 授权范围”不得重复；不能撤销当前登录账号自己的 `SUPER_ADMIN` |
| 授权范围 | `GLOBAL` 不得填写 `scopeRefId`；`DEPARTMENT`、`ROOM` 必须填写 `scopeRefId` |

角色编码固定为 7 个系统角色：`STUDENT`、`TEACHER`、`DEPARTMENT_APPROVER`、`CLASSROOM_ADMIN`、`OPERATION_ADMIN`、`MAINTENANCE_WORKER`、`SUPER_ADMIN`。前端目前只取首个角色决定首页和导航。

## 6. 已实现接口概览

接口详细字段以 `docs/api/` 下对应契约为准，各模块完整清单见 `docs/backend/<module>.md`。

### 6.1 D-RBAC（`common-layer-D-rbac-auth.openapi.yaml`）

全部以 `/api/v1` 为前缀：

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | `/auth/register` | 注册并直接返回 Token（201） | 公开 |
| POST | `/auth/login` | 登录 | 公开 |
| POST | `/auth/logout` | 退出（204） | 登录 |
| GET | `/auth/me` | 当前用户资料 | 登录 |
| GET | `/auth/roles` | 当前用户角色 | 登录 |
| GET | `/departments` | 院系列表 | 公开 |
| GET | `/users` | 分页查询用户（`page`、`size`、`keyword`、`roleCode`、`departmentId`） | 超级管理员 |
| GET | `/users/{id}` | 用户详情 | 本人或超管 |
| PUT | `/users/{id}` | 更新资料 | 本人或超管 |
| DELETE | `/users/{id}` | 删除用户（204） | 超管 |
| PUT | `/users/{id}/password` | 修改密码（204） | 本人或超管 |
| GET | `/users/{id}/roles` | 用户角色 | 本人或超管 |
| PUT | `/users/{id}/roles` | 重新分配角色 | 超管 |
| GET | `/health` | 服务健康检查 | 公开 |

`/actuator/health` 由 Spring Actuator 提供，部署脚本以它判断就绪。

### 6.2 D-Space（`common-layer-D-space-seat.openapi.yaml`）

- 空间：`POST /api/v1/rooms`、`GET /api/v1/rooms`、`GET /api/v1/rooms/{roomId}`、`PUT /api/v1/rooms/{roomId}`、`PATCH /api/v1/rooms/{roomId}/status`。
- 座位：`GET/POST /api/v1/rooms/{roomId}/seats`、`POST /api/v1/rooms/{roomId}/seats/batch`、`GET/PUT /api/v1/seats/{seatId}`、`PATCH /api/v1/seats/{seatId}/status`。
- 开放时间：`GET/PUT /api/v1/rooms/{roomId}/opening-times`。
- 待暴露：契约中的 `GET /internal/v1/rooms/{roomId}/snapshot`、`GET /internal/v1/seats/{seatId}/snapshot` 仅有 Service 方法，尚未提供 Controller。

### 6.3 D-Notify/Audit（`common-layer-D-notify-audit.openapi.yaml`）

- 内部写入：`POST /internal/v1/notifications`（202）、`POST /internal/v1/audit-logs`（201/200）。
- 查询与重试：`GET /api/v1/notifications`、`GET /api/v1/notifications/me`、`GET /api/v1/audit-logs`、`POST /api/v1/notifications/{notificationId}/retry`。

### 6.4 M3 物业报修（`module-M3-repair.openapi.yaml`）

- 工单：`GET/POST /api/v1/repair-orders`、`GET /api/v1/repair-orders/{id}`，以及 `/assign`、`/start`、`/progress`、`/complete`、`/acceptance`、`/acceptor`、`/cancel`、`/evaluation` 状态操作。
- 辅助：`GET /api/v1/repair-workers`、`GET /api/v1/repair-rooms`、`GET /api/v1/repair-rooms/{id}/seats`、`POST /api/v1/repair-attachments`、`GET /api/v1/repair-orders/{id}/attachments/{attachmentId}`。

M2 提供申请列表和详情查询，M1 预约接口待开发。

## 7. 统一响应与错误

- 成功响应直接返回业务 JSON；分页统一为 `{ items, page, size, total }`（`PageResponse`）。
- 错误响应统一为：

```json
{
  "code": "AUTH_INVALID_CREDENTIALS",
  "message": "用户名或密码错误",
  "timestamp": "2026-12-11T10:00:00Z",
  "path": "/api/v1/auth/login",
  "fieldErrors": [{ "field": "password", "message": "..." }]
}
```

`fieldErrors` 仅在参数校验失败时出现；不得返回堆栈、SQL 或内部路径。

常见错误码：

| 错误码 | HTTP | 含义 |
| --- | --- | --- |
| `VALIDATION_ERROR` | 400 | 参数校验失败 |
| `AUTH_TOKEN_MISSING` | 401 | 未提供登录凭证 |
| `AUTH_TOKEN_INVALID` | 401 | 凭证无效或过期 |
| `AUTH_TOKEN_REVOKED` | 401 | 凭证已退出或撤销 |
| `AUTH_INVALID_CREDENTIALS` | 401 | 用户名或密码错误 |
| `AUTH_FORBIDDEN` | 403 | 已登录但无权限 |
| `USER_NOT_FOUND` | 404 | 用户不存在 |
| `USERNAME_EXISTS` / `USER_NO_EXISTS` | 409 | 用户名或学号/工号冲突 |
| `SELF_DELETE_FORBIDDEN` / `SELF_SUPER_ADMIN_REQUIRED` | 409 | 保护当前超管账号 |
| `DUPLICATE_ROLE_IN_REQUEST` | 400 | 重复角色授权 |
| `USER_OLD_PASSWORD_MISMATCH` | 400 | 旧密码不正确 |
| `IDEMPOTENCY_CONFLICT` / `INVALID_ARGUMENT` | 409 / 400 | 通知重复提交幂等冲突或参数不合法 |
| `UNAUTHORIZED` | 401 | 内部接口服务间凭证缺失或无效 |
| `AUDIT_UNAVAILABLE` / `M1_UNAVAILABLE` | 503 | d-space 审计或预约联动端口未就绪，变更未提交 |
| `MAINTENANCE_CONFLICT` / `REPAIR_STATE_CONFLICT` | 409 | 维修限制版本冲突 / 报修工单状态冲突 |

新增业务错误必须在对应契约中登记稳定错误码，并在 Service 中通过 `ApiException` 抛出。

## 8. 数据访问与数据库

- 数据访问存在两种方式：`d-rbac`、`d-space` 使用 MyBatis 接口（`d-space` 含 XML Mapper）；`d-notify-audit`、`m3-repair` 使用 `NamedParameterJdbcTemplate` 编写参数化 SQL；`m1-seat` 的 `MaintenanceConstraint` 使用注解 Mapper。Mapper 由模块配置类或启动类 `@MapperScan` 注册。
- 表名与字段使用小写 `snake_case`，关键表包含 `created_at`、`updated_at`。
- 事务边界在 Service；当前用户删除为物理删除；M3 的业务日志、资源同步与事件 outbox 与业务写入在同一事务内落库，由定时任务异步重试。
- 应用**不自动执行迁移**。Flyway 由独立容器在应用启动前运行，扫描 `database/migration/` 与 `database/seed/`。
- `V1__init_schema.sql` 已包含全库 29 张表：`sys_*` 4 张、`d_*` 5 张、`m1_*` 6 张、`m2_*` 7 张、`m3_*` 7 张；`V2__notification_submission.sql` 新增 `d_notification_submission`（通知提交幂等去重）。已执行脚本禁止修改，后续结构变化新增更高版本脚本。
- 种子数据为可重复迁移：`R__init_demo_user.sql`（院系、演示账号）、`R__init_sys_role.sql`（系统角色）、`R__init_sys_user_role.sql`（账号角色绑定），必须保持幂等并注意执行顺序。

## 9. 配置

配置文件：`backend/app/src/main/resources/application.yml`。所有关键配置均可用环境变量覆盖。

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | 服务端口 |
| `DB_URL` | 本地 `campus_resource` | JDBC 连接串 |
| `DB_USERNAME` / `DB_PASSWORD` | 开发账号 | 数据库凭证 |
| `JWT_SECRET` | 仓库内开发默认值 | HS256 密钥，至少 32 字节，生产必须覆盖 |
| `JWT_EXPIRES_IN` | `7200` | Token 有效期（秒） |
| `M3_ATTACHMENT_DIR` | `./data/repair-attachments` | 报修附件存储目录，生产需使用持久目录 |
| `M3_CONTACT_KEY` | 回退到 `JWT_SECRET` | 报修联系方式 AES-GCM 加密密钥，生产须独立稳定配置 |
| `NOTIFY_MAIL_FROM` / `SPRING_MAIL_*` | 空 | 通知邮件发件人与 SMTP 配置；未配置时通知记为发送失败 |
| `D_INTERNAL_M1_TOKEN` / `D_INTERNAL_M2_TOKEN` / `D_INTERNAL_M3_TOKEN` / `D_INTERNAL_D_TOKEN` | 空 | `/internal/v1` 按来源模块校验的 `X-Internal-Token` 凭证 |

生产环境中后端只绑定 `127.0.0.1:8080` 供健康检查，由前端 Nginx 代理 `/api/`；MySQL 不暴露公网端口。

## 10. 测试与验证

- 框架：JUnit 5 + Mockito，位于各模块 `src/test/java`。
- 当前测试：`d-rbac` 52 个（JWT、过滤器、Service、Controller）；`d-space` 115 个（RBAC 客户端、Controller、Mapper、Service、写事务与状态流转）；`d-notify-audit` 4 个（幂等、冲突校验、审计校验、管理范围）；`m3-repair` 4 个（取消限制、越权拦截、返修校验、图片校验）；`app` 1 个健康检查测试。
- CI 执行 `mvn -B -f backend/pom.xml verify`，失败则禁止部署。
- 接口集成材料：`tests/integration/postman/d-space-seat.postman_collection.json`（42 条用例，可通过 Newman 运行）和 `tests/integration/m3-repair/local_smoke.py`（启动本地 MySQL、后端、前端与邮件接收器的冒烟脚本）；自动化集成测试尚未纳入 CI。

新增业务逻辑必须补充单元测试，至少覆盖成功、参数错误、权限不足和关键业务冲突；跨模块链路必须有调用真实接口的集成测试。

## 11. 新增接口或模块的步骤

新增接口（以已有模块为例）：

1. 确认需求编号与 OpenAPI 契约已存在且已审核；契约未确认不得先实现。
2. 在对应模块补 DTO、服务与 Controller（数据访问按模块现有方式选择 MyBatis 或 `NamedParameterJdbcTemplate`）。
3. 在 Service 中显式做权限校验与事务声明。
4. 错误使用 `ApiException` 与稳定错误码，成功分页使用 `PageResponse`。
5. 补充单元测试，覆盖成功、校验失败、无权限和业务冲突。
6. 同步更新契约、需求文档和必要的数据库迁移。

新增模块：

- 模块必须是 Maven 子模块，并在 `app/pom.xml` 中声明依赖。
- 包名遵循 `com.campus.<module>`；启动类统一扫描 `com.campus`，无需额外注册。
- 需建表时新增 `V<n>__*.sql` 迁移，并同步表设计文档。
- 跨模块调用必须走公开接口或内部接口，禁止直连对方表。

## 12. 已知缺口与风险

- `m1-seat` 已实现 `MaintenanceConstraint` 维修限制服务，预约主流程待开发。M2 提交路径通过 Spring Security 使用 D-RBAC 当前用户资料和 M2 授权规则，M2-004 使用当前请求身份查询，申请持久化待开发。
- `d-space` 的 8 个写接口依赖 `SpaceAuditPort`（D-A-001）与 `SpaceReservationPort`（M1 预约联动）生产适配器，当前未装配，写操作返回 503；2 个内部快照接口只有 Service 方法，尚未暴露 Controller。
- `d-notify-audit` 目前只有 M3 实现了 `NotificationRelevance`（手动重发前业务校验）；M1/M2 接入时需补充各自规则；邮件通道需配置 SMTP，否则通知停留在失败记录。
- `m3-repair` 与 M1 预约主流程、M2 审批流程的联动尚待 M1/M2 落地后联合验证；附件保存在本地目录，部署需挂载持久卷。
- JWT 黑名单为单实例内存，重启失效，多实例部署前需替换为共享存储。
- 授权规则分散在 Service 中，缺少统一的注解或拦截机制，新增接口容易漏校验。
- 未捕获的运行时异常仍走 Spring 默认错误响应，错误结构可能与统一契约不一致。
- 部署与回滚 ADR 尚未建立；当前回滚依赖重新部署上一可用镜像 SHA。

## 13. 模块开发进展

| 模块 | 进展文档 | 当前状态摘要 |
| --- | --- | --- |
| M1 座位预约 | [`m1-seat.md`](./m1-seat.md) | 仅有 `MaintenanceConstraint`，预约主流程未实现 |
| M2 教室预约 | [`m2-classroom.md`](./m2-classroom.md) | 已接入 M2-001，M2-004 列表及详情已接入，提交待实现 |
| M3 物业报修 | [`m3-repair.md`](./m3-repair.md) | 已按契约实现全流程与 M1/D 联动，4 个单元测试 + 本地冒烟脚本 |
| D-RBAC | [`d-rbac.md`](./d-rbac.md) | 身份认证与用户角色管理已实现，52 个测试 |
| D-Space | [`d-space.md`](./d-space.md) | 主数据管理已实现，115 个测试；写接口待审计/预约联动端口装配 |
| D-Notify/Audit | [`d-notify-audit.md`](./d-notify-audit.md) | 通知、审计、内部鉴权与邮件投递已实现，4 个测试 |
