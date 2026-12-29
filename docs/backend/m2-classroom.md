# M2 整教室预约与审批（后端）开发进展

- 当前进度为 M2-001、M2-004。提交入口已接入教师申请资格校验，申请写入由 M2-003 实现。
- 相关文档：需求 [`docs/requirements/modules/m2-classroom.md`](../requirements/modules/m2-classroom.md)；集成 [`docs/requirements/integrations/`](../requirements/integrations/)；表设计 [`docs/database-design/`](../database-design/)；前端进展 [`docs/frontend/m2-classroom.md`](../frontend/m2-classroom.md)。

## 模块位置与依赖

- Maven 模块：`backend/m2-classroom`，包名 `com.campus.m2`。
- 依赖 `common` 和 MyBatis。
- 负责组：M2 组。
- `ApplicationEligibility` 判断教师授权范围。`app` 中的 `ClassroomSubmissionAuthorization` 使用当前登录身份调用 D-RBAC 的 `AuthService.profile`，逐条匹配授权。

## 当前状态说明

- `POST /api/v1/classroom-applications` 通过 JWT 认证后，须具有有效所属院系，并持有全局或覆盖本人院系的教师授权。缺少身份返回 401，资格不足返回 403。放行仅代表具备申请资格。
- 数据库表设计已完成，对应 V1 脚本中的 7 张 `m2_*` 表，查询只读取申请与审批任务两张表。
- M2-004 由 app 的 ClassroomQueryController 适配当前 JWT 身份，ApplicationQueryService 在只读事务内通过 MyBatis 查询。列表与总数复用详情的数据范围，越权与不存在均返回 404。
- 前端 4 个页面雏形（发起申请、我的申请、审批中心、审批规则）中两个查询页已接入真实接口；申请页在真实模式下会读取 `d-space` 空间列表与 `d-rbac` 院系列表。

## 后续依赖

- 跨模块链路：M2 → D（身份权限、空间主数据）；M2 → M1（整教室占用与解除）。
- 需先确认 OpenAPI 契约、审批状态机与超时任务设计，再实现接口与测试。

## 测试与验证

- `ApplicationEligibilityTest` 覆盖角色和范围组合，随 Maven 构建执行。
- 在独立 MySQL 测试库载入仓库迁移和演示种子后，配置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 和 `M2_TEST_DEMO_DB=true`，运行 `mvn -B -f backend/pom.xml verify`。集成测试使用真实 RBAC 登录和 JWT 过滤链，测试专用处理器用 204 标识放行。M2-003 实现时应改用真实提交结果断言。

## 待办与缺口

- 确认 M2 后续写操作契约与集成需求。
- 实现教室申请、多级审批、驳回、撤销、超时自动撤销、占用/释放及审批规则管理接口。
- 接入 D 空间主数据、M1 占用与解除链路。
- 补齐单元测试与集成测试并纳入 CI。

## M2-005 多级审批通过

POST /api/v1/classroom-applications/{applicationId}/approve。成功返回 204，重复操作或旧版本返回 409。M2ActionTest 使用隔离数据库和真实 JWT。

## M2-006 审批驳回

POST /api/v1/classroom-applications/{applicationId}/reject。成功返回 204，重复操作或旧版本返回 409。M2ActionTest 使用隔离数据库和真实 JWT。

## M2-007 撤销本人申请

POST /api/v1/classroom-applications/{applicationId}/cancel。成功返回 204，重复操作或旧版本返回 409。M2ActionTest 使用隔离数据库和真实 JWT。

## M2-011 审批规则配置

ApprovalRuleController 提供列表、新增、编辑和启停。ApprovalRules 通过 D-RBAC 校验当前用户的全局管理角色、院系和审批人，通过 D-Space 的教室快照验证教室 ID。运行 M2RuleIntegrationTest 需要隔离 MySQL 及 M2_TEST_DEMO_DB=true。规则审计尚未向 D 投递。
