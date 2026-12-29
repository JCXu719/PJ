# M3 物业报修（后端）开发进展

- 更新时间：2026-12-28
- 当前状态：已按契约实现报修全流程（上报、派单、维修、超时升级、验收、评价）、附件存储、联系方式加密与 M1/D 跨模块联动，共 4 个单元测试；提供本地端到端冒烟脚本。
- 相关文档：需求 [`docs/requirements/modules/m3-repair.md`](../requirements/modules/m3-repair.md)；集成 [`docs/requirements/integrations/m3-repair-integration.md`](../requirements/integrations/m3-repair-integration.md)；表设计 [`docs/database-design/`](../database-design/)；契约 [`docs/api/module-M3-repair.openapi.yaml`](../api/module-M3-repair.openapi.yaml)；前端进展 [`docs/frontend/m3-repair.md`](../frontend/m3-repair.md)。

## 模块位置与依赖

- Maven 模块：`backend/m3-repair`，包名 `com.campus.m3`。
- 依赖：`common`、`d-rbac`、`d-space`、`d-notify-audit`、`m1-seat`。
- 跨模块调用：通知/审计走 D 模块内 Java 服务（共享同一事务）；维修限制走 M1 `MaintenanceConstraint`；空间/座位只读信息走 `d-space` 的 `RepairSpaceDirectory`。
- 数据访问：`NamedParameterJdbcTemplate` 参数化 SQL（`RepairStore`）。
- 负责组：M3 组。

## 已实现接口

均以 `/api/v1` 为前缀：

| 类别 | 方法与路径 | 说明 |
| --- | --- | --- |
| 工单 | `GET /repair-orders` | 工单列表（支持 `view` 可见范围与状态过滤） |
| 工单 | `GET /repair-orders/{id}` | 工单详情与时间线 |
| 工单 | `POST /repair-orders` | 故障上报（`requestId` 幂等） |
| 工单 | `POST /repair-orders/{id}/assign` | 派单/改派 |
| 工单 | `POST /repair-orders/{id}/start` | 开始维修 |
| 工单 | `POST /repair-orders/{id}/progress` | 更新维修进度 |
| 工单 | `POST /repair-orders/{id}/complete` | 提交完工结果 |
| 工单 | `POST /repair-orders/{id}/acceptance` | 验收通过或不通过（返修需原因） |
| 工单 | `POST /repair-orders/{id}/acceptor` | 指定/变更验收人 |
| 工单 | `POST /repair-orders/{id}/cancel` | 撤销工单 |
| 工单 | `POST /repair-orders/{id}/evaluation` | 完工后评价 |
| 辅助 | `GET /repair-workers` | 维修人员列表 |
| 辅助 | `GET /repair-rooms` | 报修可选空间列表 |
| 辅助 | `GET /repair-rooms/{id}/seats` | 空间下座位列表 |
| 附件 | `POST /repair-attachments` | 上传附件（multipart） |
| 附件 | `GET /repair-orders/{id}/attachments/{attachmentId}` | 下载附件（校验访问权限，响应带 `X-Content-Type-Options: nosniff`） |

## 关键业务规则

- 状态机：`PENDING_DISPATCH`、`ASSIGNED`、`STARTING`、`PROCESSING`、`PENDING_ACCEPTANCE`、`COMPLETED`、`CANCELLED`；阶段为 `REPORT`、`RESULT`。
  - 派单允许 `PENDING_DISPATCH`/`ASSIGNED`/`PROCESSING`；
  - 开始维修 `ASSIGNED → STARTING`；进度更新仅 `PROCESSING`；
  - 完工 `PROCESSING → PENDING_ACCEPTANCE`；
  - 验收 `PENDING_ACCEPTANCE → COMPLETED`，不通过需填写原因并回到 `PROCESSING`；
  - 验收人变更适用于 `PENDING_DISPATCH` 至 `PENDING_ACCEPTANCE`；
  - 撤销允许 `PENDING_DISPATCH`/`ASSIGNED → CANCELLED`，一旦已请求空间维修限制则禁止撤销；
  - 评价仅 `COMPLETED` 可提交。
- 幂等与安全：报修携带 `requestId` 防止重复提交；联系方式使用 AES-GCM 加密，密钥由 `M3_CONTACT_KEY` 派生（未配置时回退到 `security.jwt.secret`）；`RepairService` 校验维修人员只能操作自己的工单等越权行为。
- 附件：校验为 PNG/JPEG/WebP 图片，大小 1B–5MB，仅维修人员可在 `RESULT` 阶段提交，最多 5 张；临时文件 24 小时过期并有每小时清理任务；存储在 `M3_ATTACHMENT_DIR`（生产需挂载持久目录）。
- 事件与外部联动：业务日志（`m3_repair_log`）、资源同步（`m3_resource_sync`）与事件 outbox（`m3_event_outbox`）和业务写入在同一事务落库；`RepairJobs` 定时任务按 `app.repair.poll-ms`（默认 3000ms）重试同步，按 `app.repair.escalation-ms`（默认 60000ms）执行超时升级，退避序列 `{1,2,4,8,16}`；同步时调用 M1 `MaintenanceConstraint` 申请/解除空间下架，并调用 D `NotifyService` 写入通知与审计记录。
- 重发通知前的业务校验由 `RepairNotificationRelevance` 实现 `NotificationRelevance` SPI。

## 数据与配置

- 相关表：V1 中 7 张 `m3_*` 表；通知幂等表由 D 的 `V2__notification_submission.sql` 提供。
- 环境变量/配置：`M3_ATTACHMENT_DIR`（默认 `./data/repair-attachments`）、`M3_CONTACT_KEY`（回退 `JWT_SECRET`）、`app.repair.poll-ms`、`app.repair.escalation-ms`、通知相关配置见 [`d-notify-audit.md`](./d-notify-audit.md)。

## 测试与验证

- 4 个单元测试（`RepairServiceTest`）：限制请求后禁止撤销、维修人员不可完成他人维修、返修需原因、非图片凭证被拒；另有图片类型校验逻辑（`RepairAttachments.imageType`）。
- 接口集成：`tests/integration/postman/m3-repair.postman_collection.json` 对齐 `docs/api/module-M3-repair.openapi.yaml`，覆盖 16 个接口共 40 条成功、参数错误、权限不足与状态冲突用例；运行方式见 `tests/integration/postman/README.md`。
- 本地冒烟：`tests/integration/m3-repair/local_smoke.py`（启动本地 MySQL、后端、前端与邮件接收器），说明见 `tests/integration/m3-repair/README.md`；覆盖主流程、M1 维修限制写入/解除与 D 通知审计链路；尚未纳入 CI。

## 待办与缺口

- M1 预约主流程与 M2 最终审批尚未实现，维修限制及整教室占用联动需在 M1/M2 入口落地后联合验证。
- 附件保存在本地目录，部署需挂载持久卷；清理任务为应用内定时任务。
- 邮件通知依赖 SMTP 配置，否则停留在失败记录。
- 接口集成测试尚未纳入 CI。
