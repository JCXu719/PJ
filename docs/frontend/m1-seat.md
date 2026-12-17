# M1 自习座位预约（前端）开发进展

- 更新时间：2026-12-16
- 当前状态：5 个业务页面已形成雏形，仅使用 mock/演示数据；`service.real.js` 与 `src/api/m1-seat.js` 为占位约定，M1 契约与后端主流程均未实现，真实模式不可用。
- 相关文档：需求 [`docs/requirements/modules/m1-reserve.md`](../requirements/modules/m1-reserve.md)；集成 [`docs/requirements/integrations/m1-reserve-integration.md`](../requirements/integrations/m1-reserve-integration.md)；后端进展 [`docs/backend/m1-seat.md`](../backend/m1-seat.md)。接口契约待补。

## 页面与路由

| 路由 | 视图 | 可见角色 | 已实现页面能力（mock/演示） |
| --- | --- | --- | --- |
| `/seats` | `views/SeatSearchView.vue` | `STUDENT` | 查找自习室、查看座位图、选择时段确认预约；空间与座位读取真实 D-Space 公开接口并分页拉全 |
| `/bookings` | `views/MyBookingsView.vue` | `STUDENT` | 我的预约列表、取消预约、预约签到弹窗、查看违约/信用信息 |
| `/checkin-code` | `views/CheckinCodeView.vue` | 所有登录用户 | 选择教室展示当前签到码；教室列表通过 D-Space `viewMode=ADMIN` 分页查询 |
| `/seat-admin` | `views/SeatAdminView.vue` | `CLASSROOM_ADMIN`、`OPERATION_ADMIN`、`SUPER_ADMIN` | 预约查询与管理员取消；空间列表通过 D-Space `viewMode=ADMIN` 分页查询 |
| `/seat-stats` | `views/SeatStatsView.vue` | `OPERATION_ADMIN`、`SUPER_ADMIN` | 座位运营统计（按空间汇总预约/签到/取消/违约与签到率） |

## 数据接入

- 页面通过 `modules/m1-seat/service.js` 选择实现：
  - `service.mock.js`：模块内演示数据，模拟延迟与服务端行为；
  - `service.real.js`：调用 `src/api/m1-seat.js` 的占位接口，包括预约列表/创建/取消/管理员取消/签到、占用座位查询、信用查询、教室签到码。
- `src/api/m1-seat.js` 顶部已注明为“占位接口”：路径与字段是联调临时约定，不是已确认契约；契约确认后需补充 `docs/api/` 并同步调整 `service.real.js` 与 API 封装。
- 空间与座位主数据已改为复用 `src/api/d-space.js` 真实接口：`CheckinCodeView`、`SeatAdminView` 补齐 `viewMode=ADMIN` 并用 `collectPages` 翻页；`SeatSearchView` 复用 `collectPages` 拉取完整空间与座位列表，避免超过 20 座被截断。
- 违约记录、信用扣分、签到码生成等规则仍为演示逻辑。

## 测试与验证

- 无模块专属自动化测试；`d-space` 的 `admin.test.js` 中包含 1 条相关用例：验证 M1 预约管理与签到码页以 `ADMIN` 视角加载空间并支持翻页，不触发 403。
- 前端生产构建与 mock 关闭检查由 CI 执行。

## 待办与缺口

- M1 OpenAPI 契约、后端预约主流程（查询/预约/签到/取消/违约/历史复用）均未实现，真实模式不可用。
- 后端仅实现供 M3 使用的 `MaintenanceConstraint` 维修限制服务；新预约对维修限制、开放时间和院系开放范围的校验需在 M1 主流程落地后联调。
- Mock 数据保存在内存中，刷新页面恢复初始状态。
- 前端自动化测试待补。
