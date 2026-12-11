# 后端总体设计

- 状态：与 `backend/` 当前实现同步（2026-12-11）。
- 用途：帮助人类开发者与 AI 理解后端模块边界、请求链路、认证授权和数据访问方式，安全地新增接口或实现新模块。
- 相关文档：项目约束见根目录 `AGENTS.md`；业务需求见 `docs/requirements/`；表设计见 `docs/database-design/`；接口契约见 `docs/api/`；前端实现见 `docs/frontend/README.md`。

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
- 对外接口统一 `/api/v1/...`，内部接口规划为 `/internal/v1/...`（尚未实现）。

## 2. 模块与依赖

| 模块 | 职责 | 当前状态 |
| --- | --- | --- |
| `common` | 统一错误结构、分页响应、业务异常与全局异常处理 | 已实现 |
| `d-rbac` | 注册登录、JWT、个人信息、用户管理、角色分配、院系查询 | 已实现并有测试 |
| `d-space` | 自习室、座位、开放时段主数据 | 仅包结构 |
| `d-notify-audit` | 通知发送与重试、操作审计 | 仅包结构 |
| `m1-seat` | 座位查询、预约、签到、违约与历史 | 仅包结构 |
| `m2-classroom` | 教室申请、多级审批、占用与释放 | 仅包结构 |
| `m3-repair` | 报修、派单、维修、升级、验收与评价 | 仅包结构 |
| `app` | 启动类、安全过滤链、健康检查 | 已实现 |

Maven 依赖方向：

```text
app ──► 全部业务模块 + common
业务模块 ──► common
```

业务模块之间当前没有直接依赖；后续跨模块协作必须通过已确认的接口完成，不得通过共享表或内部类直连。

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

## 6. 已实现接口

全部以 `/api/v1` 为前缀；详细字段以 `docs/api/common-layer-D-rbac-auth.openapi.yaml` 为准。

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

新增业务错误必须在对应契约中登记稳定错误码，并在 Service 中通过 `ApiException` 抛出。

## 8. 数据访问与数据库

- MyBatis 3 + XML Mapper，`map-underscore-to-camel-case: true`；Mapper 接口使用 `@Mapper`，由各模块配置类 `@MapperScan` 注册。
- 表名与字段使用小写 `snake_case`，关键表包含 `created_at`、`updated_at`。
- 事务边界在 Service；当前用户删除为物理删除。
- 应用**不自动执行迁移**。Flyway 由独立容器在应用启动前运行，扫描 `database/migration/` 与 `database/seed/`。
- `V1__init_schema.sql` 已包含全库 29 张表：`sys_*` 4 张、`d_*` 5 张、`m1_*` 6 张、`m2_*` 7 张、`m3_*` 7 张。已执行脚本禁止修改，后续结构变化新增更高版本脚本。
- 种子数据为可重复迁移：`R__init_demo_user.sql`（院系、演示账号）、`R__init_sys_role.sql`（系统角色）、`R__init_sys_user_role.sql`（账号角色绑定），必须保持幂等并注意执行顺序。

当前只有 `d-rbac` 拥有 Mapper 与 XML；其余模块尚未建立数据访问层。

## 9. 配置

配置文件：`backend/app/src/main/resources/application.yml`。所有关键配置均可用环境变量覆盖。

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | 服务端口 |
| `DB_URL` | 本地 `campus_resource` | JDBC 连接串 |
| `DB_USERNAME` / `DB_PASSWORD` | 开发账号 | 数据库凭证 |
| `JWT_SECRET` | 仓库内开发默认值 | HS256 密钥，至少 32 字节，生产必须覆盖 |
| `JWT_EXPIRES_IN` | `7200` | Token 有效期（秒） |

生产环境中后端只绑定 `127.0.0.1:8080` 供健康检查，由前端 Nginx 代理 `/api/`；MySQL 不暴露公网端口。

## 10. 测试与验证

- 框架：JUnit 5 + Mockito，位于各模块 `src/test/java`。
- 当前 `d-rbac` 有 52 个测试，覆盖 JWT、过滤器、Service 与 Controller；`app` 有 1 个健康检查测试。
- CI 执行 `mvn -B -f backend/pom.xml verify`，失败则禁止部署。
- 接口集成测试与跨模块集成测试尚未落地，占位目录见 `tests/integration/`。

新增业务逻辑必须补充单元测试，至少覆盖成功、参数错误、权限不足和关键业务冲突；跨模块链路必须有调用真实接口的集成测试。

## 11. 新增接口或模块的步骤

新增接口（以已有模块为例）：

1. 确认需求编号与 OpenAPI 契约已存在且已审核；契约未确认不得先实现。
2. 在对应模块补 DTO、Mapper（接口 + XML）、Service、Controller。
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

- `d-space`、`d-notify-audit`、`m1-seat`、`m2-classroom`、`m3-repair` 目前只有包结构：D 层后两者的 OpenAPI 契约已建立但尚无实现，M1–M3 契约与实现均待补。
- `/internal/v1` 内部接口与 `X-Internal-Token` 服务间鉴权尚未实现。
- JWT 黑名单为单实例内存，重启失效，多实例部署前需替换为共享存储。
- 授权规则分散在 Service 中，缺少统一的注解或拦截机制，新增接口容易漏校验。
- 未捕获的运行时异常仍走 Spring 默认错误响应，错误结构可能与统一契约不一致。
- 部署与回滚 ADR 尚未建立；当前回滚依赖重新部署上一可用镜像 SHA。
- 操作审计、通知等公共能力尚未接入，业务状态变更的可追溯性待实现。
