# D-Space 空间与座位主数据（后端）开发进展

- 更新时间：2026-12-16
- 当前状态：空间、座位与开放时段主数据查询和状态流转已实现，共 115 个单元测试；写接口依赖的 `SpaceAuditPort` 与 `SpaceReservationPort` 生产适配器尚未装配，真实模式下写操作返回 503；2 个内部快照接口仅有 Service 方法，未暴露 Controller。
- 相关文档：需求 [`docs/requirements/common-layer/`](../requirements/common-layer/)；表设计 [`docs/database-design/`](../database-design/)；契约 [`docs/api/common-layer-D-space-seat.openapi.yaml`](../api/common-layer-D-space-seat.openapi.yaml)；前端进展 [`docs/frontend/d-space.md`](../frontend/d-space.md)。

## 模块位置与依赖

- Maven 模块：`backend/d-space`，包名 `com.campus.d.space`。
- 依赖：`common`；通过本机回环 HTTP 调用 `d-rbac` 的 `/api/v1/auth/me` 与 `/api/v1/departments`（`RbacClient`，仅允许 `127.0.0.1`，禁代理/重定向，超时 1s/3s，映射 401/403 与 503 `RBAC_UNAVAILABLE`）。
- 对外只读接口 `RepairSpaceDirectory` 供 M3 读取 `d_room`/`d_seat`，不暴露数据表。
- 负责组：M1 组（见 [`docs/decisions/02-common-layer-ownership.md`](../decisions/02-common-layer-ownership.md)）。
- 数据访问：MyBatis 接口 + XML Mapper（`RoomMapper`、`SeatMapper`、`RoomOpeningTimeMapper`）。

## 已实现接口

均以 `/api/v1` 为前缀：

| 类别 | 方法与路径 | 说明 |
| --- | --- | --- |
| 空间 | `POST /rooms` | 新建空间（校管/运营/超管） |
| 空间 | `GET /rooms` | 分页查询空间，支持 `viewMode=PUBLIC/ADMIN` 等过滤 |
| 空间 | `GET /rooms/{roomId}` | 空间详情（含开放时间、座位汇总等） |
| 空间 | `PUT /rooms/{roomId}` | 修改空间资料 |
| 空间 | `PATCH /rooms/{roomId}/status` | 修改空间状态（`NORMAL`/`DISABLED`/`RETIRED`） |
| 座位 | `GET /rooms/{roomId}/seats` | 分页查询座位，支持 `viewMode`、插座、座位号等过滤 |
| 座位 | `POST /rooms/{roomId}/seats` | 新增座位 |
| 座位 | `POST /rooms/{roomId}/seats/batch` | 批量新增座位（非空且不超过 200 个） |
| 座位 | `GET /seats/{seatId}` | 座位详情 |
| 座位 | `PUT /seats/{seatId}` | 修改座位编号与插座属性 |
| 座位 | `PATCH /seats/{seatId}/status` | 修改座位状态 |
| 开放时间 | `GET /rooms/{roomId}/opening-times` | 查询开放时段 |
| 开放时间 | `PUT /rooms/{roomId}/opening-times` | 全量替换开放时段（同一事务内删除并批量写入） |

内部快照：`getInternalRoomSnapshot`、`getInternalSeatSnapshot` 已实现 Service 方法，尚未提供 `/internal/v1/...` Controller。

## 关键业务规则

- 枚举：`ResourceStatus { NORMAL, DISABLED, RETIRED }`、`RoomType { CLASSROOM, LIBRARY_STUDY, OTHER_STUDY }`、`ViewMode { PUBLIC, ADMIN }`。
- 身份视角（`RoomAccess`）：`PUBLIC` 下学生按全局范围并用 `departmentId` 过滤；`ADMIN` 下 `GLOBAL` 的 `SUPER_ADMIN`/`OPERATION_ADMIN` 可看全部，`CLASSROOM_ADMIN` 仅可管理其 `ROOM` 授权范围内的空间，其余返回 403；教室管理员可改名、管理座位与开放时间，但不可新建或注销空间。
- 写操作事务内先锁空间再锁座位并复核归属（详见 `SeatService`、`RoomService`、`OpeningTimeService`）；编号冲突最终以数据库唯一约束兜底，返回 409。
- 状态与删除保护：已注销空间/座位禁止修改（`ROOM_RETIRED`/`SEAT_RETIRED`）；注销存在有效预约的空间或座位返回 409 `ROOM_HAS_ACTIVE_RESERVATIONS`/`SEAT_HAS_ACTIVE_RESERVATIONS`；座位批量登记拒绝已注销空间（`ROOM_RETIRED`）。
- 审计与预约联动端口：`SpaceAuditPort`（D-A-001）缺失时 8 个写接口返回 503 `AUDIT_UNAVAILABLE`（变更未提交）；状态变更还需 `SpaceReservationPort` 的 `requireReady`（M1 预约联动），缺失返回 503 `M1_UNAVAILABLE`。

## 测试与验证

- 115 个单元测试，分布于 `RbacClientTest`、`OpeningTimeControllerTest`、`ResourceStatusControllerTest`、`RoomControllerTest`、`SeatControllerTest`、`SpaceMapperTest`、`RoomServiceTest`、`RoomWriteServiceTest`、`SeatServiceTest` 等测试类。
- 接口集成材料：`tests/integration/postman/d-space-seat.postman_collection.json`（42 条用例，可通过 Newman 运行），说明见 `tests/integration/postman/README.md`；尚未纳入 CI。

## 待办与缺口

- 装配 `SpaceAuditPort` 生产适配器（对接 D 通知与审计）与 `SpaceReservationPort` 生产适配器（对接 M1 预约/维修限制联动），当前写接口返回 503。
- 暴露契约中的 `GET /internal/v1/rooms/{roomId}/snapshot`、`GET /internal/v1/seats/{seatId}/snapshot` Controller。
- 集成测试纳入 CI 前需先完成端口装配。
