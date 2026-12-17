# D-Notify/Audit（前端）开发进展

- 更新时间：2026-12-16
- 当前状态：我的通知、通知记录、操作审计三个页面已完成；请求封装已按契约对齐，后端 `d-notify-audit` 已实现，真实模式可直接联调；Mock 模式保留。
- 相关文档：需求 [`docs/requirements/common-layer/notify-audit.md`](../requirements/common-layer/notify-audit.md)；契约 [`docs/api/common-layer-D-notify-audit.openapi.yaml`](../api/common-layer-D-notify-audit.openapi.yaml)；后端进展 [`docs/backend/d-notify-audit.md`](../backend/d-notify-audit.md)。

## 页面与路由

| 路由 | 视图 | 可见角色 | 已实现功能 |
| --- | --- | --- | --- |
| `/notifications` | `views/MyNotificationsView.vue` | 所有登录用户 | 查询本人通知列表，按来源模块、发送状态筛选，展示发送状态与时间 |
| `/admin/notifications` | `views/NotificationAdminView.vue` | `OPERATION_ADMIN`、`SUPER_ADMIN` | 按时间范围、业务编号、来源模块、状态查询通知记录；显示接收人与发送状态；对失败通知执行重发 |
| `/admin/audit-logs` | `views/AuditLogView.vue` | `OPERATION_ADMIN`、`SUPER_ADMIN` | 按时间范围、操作人 ID、业务编号、来源模块、结果查询操作审计记录，展示状态流转与操作人姓名 |

## 数据接入

- 页面直接调用 `src/api/d-notify-audit.js`：
  - `listNotifications(params)` → `GET /notifications`（管理端）；
  - `listMyNotifications(params)`：Mock 模式复用 `listNotifications`，真实模式调用 `GET /notifications/me`，仅携带筛选参数，不再传 `receiverId`；
  - `retryNotification(notificationId, idempotencyKey)` → `POST /notifications/{id}/retry`，请求头 `Idempotency-Key`；页面为同一通知的多次重试保留稳定幂等键，避免重复提交；
  - `listAuditLogs(params)` → `GET /audit-logs`。
- 查询结果统一按后端分页结构 `{ items, page, size, total }` 读取，每次请求 `size: 50`。
- 管理页通过 `src/api/d-rbac.js` 的 `listUsers({ size: 100 })` 获取用户姓名映射。
- Mock 模式由 `src/api/mock/d-notify-audit.mock.js` 模拟通知、重发幂等键校验与审计数据；与真实后端共用页面代码。

## 测试与验证

- 无模块专属前端自动化测试；依赖 `npm run build`、Mock 演示与真实模式手工验收。
- 后端有 4 个单元测试覆盖幂等重放、冲突/重复接收人、审计结果校验、管理范围；M3 的 `tests/integration/m3-repair/local_smoke.py` 联调覆盖 D-N-001～D-N-003、D-A-001～D-A-002。

## 待办与缺口

- 真实模式下通知重发依赖后端配置邮件通道（`SPRING_MAIL_*`、`NOTIFY_MAIL_FROM`）与来源模块的业务有效性规则（当前 M3 已实现 `NotificationRelevance`，M1/M2 待接入）。
- 顶部通知铃铛仍为固定入口，未接入未读计数。
- 列表为单页查询（`size: 50`），未提供分页控件；数据量大时需补充分页。
- 前端自动化测试待补。
