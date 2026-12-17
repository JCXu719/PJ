# M1 自习座位预约（后端）开发进展

- 更新时间：2026-12-16
- 当前状态：仅实现供 M3 物业报修调用的 `MaintenanceConstraint` 维修限制服务；座位查询、预约、签到、违约与历史等主流程均未实现，OpenAPI 契约待补充。
- 相关文档：需求 [`docs/requirements/modules/m1-reserve.md`](../requirements/modules/m1-reserve.md)；集成 [`docs/requirements/integrations/`](../requirements/integrations/)；表设计 [`docs/database-design/`](../database-design/)；前端进展 [`docs/frontend/m1-seat.md`](../frontend/m1-seat.md)。

## 模块位置与依赖

- Maven 模块：`backend/m1-seat`，包名 `com.campus.m1`。
- 依赖：`common`。
- 负责组：M1 组；`MaintenanceConstraint` 被 `m3-repair` 通过 Java 接口调用，并被 `app` 的 `@MapperScan` 扫描。
- 当前源码：`MaintenanceConstraint.java`、`package-info.java`。

## 已实现能力：维修限制 `MaintenanceConstraint`

- 方法：`apply(orderId, roomId, version, block, timestamp)`。
- 幂等写入 `m1_seat_constraint`，状态为 `ACTIVE`/`RELEASED`，带锁与版本检查；版本冲突抛出 `MAINTENANCE_CONFLICT`（409）。
- 供 M3 在维修流程中申请下架/恢复空间与座位时调用，用于保障“维修下架与恢复”跨模块链路。
- 当前无 Controller、无 HTTP 接口、无独立单元测试。

## 数据库与契约

- 相关表：V1 脚本中的 `m1_*` 表（6 张）及 `m1_seat_constraint` 维修限制表。
- OpenAPI 契约尚未建立；`docs/api/` 中暂无 `module-M1-seat.openapi.yaml`。
- 前端 `src/api/m1-seat.js` 中路径为联调占位约定，真实模式不可用。

## 测试与验证

- 无模块单元测试；需要建造表与 `MaintenanceConstraint` 逻辑后续补充测试。
- M3 本地冒烟脚本 `tests/integration/m3-repair/local_smoke.py` 覆盖了维修限制写入/解除的链路。

## 待办与缺口

- 建立 M1 OpenAPI 契约与跨模块集成文档。
- 实现座位查询、预约、签到、违约记录、历史复用等主流程接口。
- 提供座位可用性判断，落实 M3 维修下架后不可预约的联动。
- 补齐单元测试、接口集成测试及 CI 集成。
- M1 主流程尚未开发，属于 M1 组后续排期；`MaintenanceConstraint` 字段与语义变更需同步 M3 与需求文档。
