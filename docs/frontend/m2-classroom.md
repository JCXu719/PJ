# M2 整教室预约与审批（前端）开发进展

- 更新时间：2026-12-16
- 当前状态：真实模式下我的申请与审批中心共用 QueryView.vue，按状态、教室 ID、时间区间查询，每页 20 条。点击详情读取有序审批记录。演示模式保留原页面。
- 相关文档：需求 [`docs/requirements/modules/m2-classroom.md`](../requirements/modules/m2-classroom.md)；集成 [`docs/requirements/integrations/m2-classroom-intergration.md`](../requirements/integrations/m2-classroom-intergration.md)；后端进展 [`docs/backend/m2-classroom.md`](../backend/m2-classroom.md)。接口契约待补。

## 页面与路由

| 路由 | 视图 | 可见角色 | 已实现页面能力（mock/演示） |
| --- | --- | --- | --- |
| `/classrooms/apply` | `views/ApplyView.vue` | `TEACHER` | 填写教室使用申请、选择空间与时段、预览审批流程、提交申请 |
| `/classrooms/my` | `views/MyApplicationsView.vue` | `TEACHER` | 查看我的申请列表与详情、撤销未结束申请 |
| `/classrooms/approvals` | `views/ApprovalCenterView.vue` | `DEPARTMENT_APPROVER`、`CLASSROOM_ADMIN` | 待审批列表、通过/驳回（填写意见）、申请总览 |
| `/classrooms/rules` | `views/ApprovalRulesView.vue` | `OPERATION_ADMIN`、`SUPER_ADMIN` | 审批规则列表、新增/编辑规则、启用/停用 |

## 数据接入

- 页面通过 `modules/m2-classroom/service.js` 选择实现：
  - `service.mock.js`：模块内演示数据，模拟延迟与服务端行为；
  - `service.real.js`：调用 `src/api/m2-classroom.js` 的占位接口，包括申请列表/创建/审批/驳回/撤销、审批规则查询/新增/更新/启停、流程预览。
- QueryView 通过 src/api/m2-classroom.js 调用 M2-004 两个 GET 接口。
- 申请页的空间下拉复用 `src/api/d-space.js` 的 `listRooms`，院系下拉复用 `src/api/d-rbac.js` 的 `listDepartments`；审批规则页的院系列表同样读取真实 D-RBAC 接口。

## 测试与验证

- 无模块专属自动化测试；依赖 Mock 演示、手工验收与 CI 生产构建检查。

## 待办与缺口

- 写操作（申请、多级审批、驳回、撤销、超时自动撤销、整教室占用与释放、审批规则）仍待接入。
- M2 → D（身份权限、空间主数据）与 M2 → M1（整教室占用与解除）的跨模块链路待后端落地后联调。
- Mock 数据保存在内存中，刷新页面恢复初始状态。
- 前端自动化测试待补。

## M2-005 多级审批通过

审批中心详情提交当前任务 ID、申请版本和可选意见。成功或冲突后刷新列表。

## M2-006 审批驳回

在审批中心详情填写理由并驳回，关闭弹窗时清除意见。

## M2-007 撤销本人申请

我的申请详情可填写撤销原因。撤销成功后如有待释放任务，列表与详情显示资源释放处理中，直到 M1 确认。
