# D-Notify/Audit 通知与操作审计（后端）开发进展

- 更新时间：2026-12-16
- 当前状态：通知发送与重试、邮件投递、操作审计写入与查询、内部写入鉴权与幂等去重已实现，共 4 个单元测试；前端通知记录、我的通知、操作审计页面已按真实接口封装。
- 相关文档：需求 [`docs/requirements/common-layer/`](../requirements/common-layer/)；表设计 [`docs/database-design/`](../database-design/)；契约 [`docs/api/common-layer-D-notify-audit.openapi.yaml`](../api/common-layer-D-notify-audit.openapi.yaml)；前端进展 [`docs/frontend/d-notify-audit.md`](../frontend/d-notify-audit.md)。

## 模块位置与依赖

- Maven 模块：`backend/d-notify-audit`，包名 `com.campus.d.notifyaudit`。
- 依赖：`common`、`d-rbac`（用于身份与角色视角判断）。
- 负责组：M3 组（见 [`docs/decisions/02-common-layer-ownership.md`](../decisions/02-common-layer-ownership.md)）。
- 数据访问：`NamedParameterJdbcTemplate` 参数化 SQL（`NotifySql`）。
- M3 通过模块内 Java 服务调用（共享同一应用事务）接入通知与审计；M1/M2 将通过 `/internal/v1` 接口接入。

## 已实现接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/internal/v1/notifications` | 内部写入通知（202），校验 `X-Internal-Token` 与来源模块 |
| POST | `/internal/v1/audit-logs` | 内部写入审计（新建 201、重放 200） |
| GET | `/api/v1/notifications` | 通知记录查询（管理视角） |
| GET | `/api/v1/notifications/me` | 我的通知 |
| GET | `/api/v1/audit-logs` | 操作审计查询（随角色和授权范围过滤） |
| POST | `/api/v1/notifications/{notificationId}/retry` | 手动重发通知（需 `Idempotency-Key`，返回 202 `RetryReceipt`） |

## 关键业务规则

- 内部鉴权：`SecurityConfig` 放行 `/internal/v1/notifications`、`/internal/v1/audit-logs`，由 `NotifyController` 校验 `X-Internal-Token`；按来源模块匹配 `D_INTERNAL_M1_TOKEN`、`D_INTERNAL_M2_TOKEN`、`D_INTERNAL_M3_TOKEN`、`D_INTERNAL_D_TOKEN`，使用常量时间比较；凭证缺失/无效返回 401 `UNAUTHORIZED`，来源不匹配返回 403。
- 通知幂等：`d_notification_submission`（`V2__notification_submission.sql`）按 `source_module + request_key + request_hash` 去重；重复提交返回 `IDEMPOTENCY_CONFLICT`（409）；重复接收人返回 `INVALID_ARGUMENT`（400）。
- 审计校验：写入时校验结果/状态一致性；查询通过 `AdminScope` 支持 `GLOBAL`、`ROOM`、`DEPARTMENT` 范围过滤，防止越权查看。
- 邮件投递：`NotificationDelivery` 定时任务（`fixedDelay = app.mail.poll-ms`，默认 3000ms）选取 `PENDING` 通知（`FOR UPDATE SKIP LOCKED`），通过 JavaMail 发送，发件人取 `app.mail.from`/`NOTIFY_MAIL_FROM`；未配置邮箱或 SMTP 时记录失败原因并停留在失败记录。
- 重发前业务校验：`NotificationRelevance` SPI 由业务模块实现，当前只有 M3 的 `RepairNotificationRelevance` 提供了规则；M1/M2 接入时需补充各自规则。

## 数据与配置

- 相关表：`d_notification`、`d_notification_submission`（V2）、`d_audit_log` 等（其余 `d_*` 表见 V1 脚本）。
- 环境变量：`D_INTERNAL_<SOURCE>_TOKEN`、`NOTIFY_MAIL_FROM`、`SPRING_MAIL_*`。

## 测试与验证

- 4 个单元测试（`NotifyServiceTest`），覆盖幂等、冲突校验、审计校验与管理范围；CI 执行 `mvn -B -f backend/pom.xml verify`。
- 与 M3 的联动通过 `tests/integration/m3-repair/local_smoke.py` 做本地冒烟验证；接口集成测试尚未纳入 CI。

## 待办与缺口

- M1/M2 接入前需实现各自的 `NotificationRelevance` 规则。
- 邮件通道需配置 SMTP，否则通知停留在失败记录。
- 若需跨模块调用，M1/M2 需按契约实现带 `X-Internal-Token` 的内部写入。
- 自动化集成测试尚未纳入 CI。
