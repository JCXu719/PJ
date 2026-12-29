# M1 自习座位预约（后端）开发进展

- 更新时间：2026-12-29
- 当前状态：已完成全部 `M1-001 ~ M1-012` 业务接口、定时任务、跨模块联动与单元测试，OpenAPI 契约已入库 [`docs/api/module-M1-seat.openapi.yaml`](../api/module-M1-seat.openapi.yaml)。
- 相关文档：需求 [`docs/requirements/modules/m1-reserve.md`](../requirements/modules/m1-reserve.md)；集成 [`docs/requirements/integrations/m1-reserve-integration.md`](../requirements/integrations/m1-reserve-integration.md)；前端进展 [`docs/frontend/m1-seat.md`](../frontend/m1-seat.md)。

## 模块位置与依赖

- Maven 模块：`backend/m1-seat`，包名 `com.campus.m1`。
- 依赖：`common`、`d-rbac`、`d-space`、`d-notify-audit`。
- 核心类：
  - `M1Contracts.java`、`M1Access.java`、`M1Store.java`：契约 DTO、角色授权范围校验与 6 张 `m1_*` 表持久化（不直接访问其他模块数据表）。
  - `M1ReservationService.java`：预约列表、占用座位查询、创建预约（今/明/后三天、整点、≤4 小时、开放时间、院系隔离、并发锁与幂等）、学生主动取消（周第 3 次暂停 24 小时）、管理员代为取消。
  - `M1CheckinAndStatsService.java`、`M1Controller.java`：每小时 6 位保留前导零签到码、前后 15 分钟窗签到、信用与暂停限制查询、自习室运营统计、违约查询与超管误记更正。
  - `M1ScheduledJobs.java`：开场前 15 分/开场后 10 分提醒、开场后 15 分超时自动取消与月 3 次违约暂停 7 天、到期自动转 `COMPLETED`。
  - `M1SpaceReservationAdapter.java`：实现 `d-space` 的 `SpaceReservationPort`，打通空间/座位停用与注销预约联动。
  - `ClassroomOccupationService.java` & `MaintenanceConstraint.java`：分别承接 M2 整教室占用/回滚与 M3 维修下架/恢复，统一写入 `m1_seat_constraint` 并记录审计。

## 测试与验证

- 单元测试：`M1ReservationServiceTest`、`M1CheckinAndRulesTest`、`MaintenanceConstraintTest`、`M1IntegrationAndJobsTest`，纳入 GitHub Actions `mvn verify`。
- 接口集成：`tests/integration/postman/m1-seat.postman_collection.json`（11 接口共 26 条用例）。
