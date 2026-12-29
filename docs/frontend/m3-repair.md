# M3 物业报修（前端）开发进展

- 更新时间：2026-12-28
- 当前状态：5 个业务页面已完成，已接入真实 M3 后端接口与 D 通知审计；真实模式请求体已对齐 OpenAPI 契约，新增模块自动化测试并纳入 `npm test`；Mock 演示模式仍保留。
- 相关文档：需求 [`docs/requirements/modules/m3-repair.md`](../requirements/modules/m3-repair.md)；集成 [`docs/requirements/integrations/m3-repair-integration.md`](../requirements/integrations/m3-repair-integration.md)；契约 [`docs/api/module-M3-repair.openapi.yaml`](../api/module-M3-repair.openapi.yaml)；后端进展 [`docs/backend/m3-repair.md`](../backend/m3-repair.md)。

## 页面与路由

| 路由 | 视图 | 可见角色 | 已实现功能 |
| --- | --- | --- | --- |
| `/repairs/new` | `views/ReportView.vue` | `STUDENT`、`TEACHER` | 故障报修：选择所在空间/座位（真实模式读取后端 `repair-rooms`）、故障类型、位置、标题、联系方式、描述、故障照片（最多 5 张，图片类型与大小由后端校验）、提交时携带 `requestId` 幂等键 |
| `/repairs/my` | `views/MyRepairsView.vue` | `STUDENT`、`TEACHER` | 我的报修列表与详情/时间线、撤销未开始维修的工单、已完工工单提交一次评价 |
| `/repairs/dispatch` | `views/DispatchView.vue` | `OPERATION_ADMIN`、`SUPER_ADMIN` | 工单队列查询、按状态筛选、派单/改派并填写说明、查看详情与附件、真实模式下对待验收工单执行“接管验收” |
| `/repairs/queue` | `views/WorkerQueueView.vue` | `MAINTENANCE_WORKER` | 我的维修工单、开始维修（等待下架确认）、更新维修进度、提交完工结果与凭证照片、定时刷新队列 |
| `/repairs/acceptance` | `views/AcceptanceView.vue` | `STUDENT`、`TEACHER`、`OPERATION_ADMIN`、`SUPER_ADMIN` | 待验收与已完成工单列表、详情与附件、验收通过或不通过（返修需填写原因） |

公共组件 `RepairAttachmentLinks.vue` 用于在工单详情中展示并下载报修/完工附件。

## 数据接入

- 页面统一通过 `modules/m3-repair/service.js`，按 `VITE_USE_MOCK` 选择 `service.mock.js` 或 `service.real.js`。
- `service.real.js` 已对齐真实契约：
  - 工单查询走 `GET /repair-orders` 的 `view` 参数（`reported`、`assigned`、`acceptance`、默认可见范围）；详情走 `GET /repair-orders/{id}`（`no-store`）；
  - 报修、派单、开工、进度、完工、验收、变更验收人、撤销、评价分别映射到对应状态操作接口；其中开工接口无请求体，进度/完工/验收/撤销/评价均只提交契约定义字段，不额外传递 `actorName`（操作人由 JWT 与后端审计记录确定）；
  - `src/api/m3-repair.js` 还封装了维修人员列表、报修空间/座位（`/repair-rooms`、`/repair-rooms/{id}/seats`）以及附件上传/下载；
  - 后端状态枚举与页面状态标签、动作名称、故障类型中文名在 `service.real.js` 中做映射（如 `PENDING_DISPATCH → PENDING_ASSIGN`、`ASSIGNED → PENDING_REPAIR`、`PROCESSING → REPAIRING`）。
- 真实模式与 Mock 模式的差异在视图中显式处理：如报修页空间/座位选择与图片上传仅在真实模式展示，维修人员选择真实模式从 `GET /repair-workers` 加载。
- Mock 模式保留完整页面演示（内存工单数据，刷新重置）。
- D 通知审计页面同样已对接真实后端（见 [`d-notify-audit.md`](./d-notify-audit.md)），M3 产生的工单通知与审计记录可在对应页面查询。

## 测试与验证

- `frontend/src/modules/m3-repair/m3.test.js` 提供 5 条自动化测试，覆盖 16 条 M3 API 路径/方法/请求体契约、状态与动作映射、故障类型枚举转换、幂等键透传、队列统计与附件链接；已纳入 `npm test`，由 CI 的 `frontend` job 执行。
- 后端 `m3-repair` 有 4 个单元测试；`tests/integration/postman/m3-repair.postman_collection.json` 提供 16 个接口共 40 条 Newman 用例；`tests/integration/m3-repair/local_smoke.py` 提供本地端到端冒烟脚本，覆盖报修主流程、M1 维修限制写入/解除、D 通知与审计链路。

## 待办与缺口

- 后端 M1 预约主流程、M2 最终审批尚未实现，跨模块限制在预约/审批入口的生效需后续联合验收。
- 队列刷新为前端定时轮询，无 WebSocket 推送。
- 前端页面组件与交互自动化测试待补；Postman 集合尚未纳入 CI 自动执行。
