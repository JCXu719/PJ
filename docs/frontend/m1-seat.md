# M1 自习座位预约（前端）开发进展

- 更新时间：2026-12-29
- 当前状态：5 个 M1 业务页面已完整接入真实后端 API（`docs/api/module-M1-seat.openapi.yaml`），同步保留开发态 Mock 兼容，新增 4 项前端自动化测试纳入 `npm test` 与 GitHub Actions CI。
- 相关文档：需求 [`docs/requirements/modules/m1-reserve.md`](../requirements/modules/m1-reserve.md)；后端进展 [`docs/backend/m1-seat.md`](../backend/m1-seat.md)。

## 页面与接入情况

| 路由 | 视图 | 真实 API 接入要点 |
| --- | --- | --- |
| `/seats` | `views/SeatSearchView.vue` | 复用 D-Space 公开空间/座位接口分页拉全，调用 `GET /api/v1/reservations/occupied-seats` 区分个人占用与 M2/M3 整室封锁，调用 `POST /api/v1/reservations` 创建预约 |
| `/bookings` | `views/MyBookingsView.vue` | 调用 `GET /api/v1/reservations?viewMode=SELF` 与 `GET /api/v1/reservations/credit`（展示暂停预约提醒横幅），真实模式下禁止学生拉取教室签到码，严格遵循 M1-006 |
| `/checkin-code` | `views/CheckinCodeView.vue` | 管理员页调用 `GET /api/v1/rooms/{roomId}/checkin-code` 展示本小时 6 位保留前导零签到码 |
| `/seat-admin` | `views/SeatAdminView.vue` | 管理员页调用 `GET /api/v1/reservations?viewMode=ADMIN` 与 `POST /api/v1/reservations/{id}/admin-cancel` |
| `/seat-stats` | `views/SeatStatsView.vue` | 监听日期区间变化，实时调用 `GET /api/v1/reservations/stats` 展示预约总数、签到率、取消与违约统计 |

## 测试与验证

- 前端自动化测试：`src/modules/m1-seat/m1.test.js`（4 项用例）与 `src/modules/d-space/admin.test.js`（20 项用例）共 24 项全部纳入 `npm test` 与 CI。
