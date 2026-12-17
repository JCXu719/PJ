# M2 整教室预约与审批（后端）开发进展

- 更新时间：2026-12-16
- 当前状态：仅有 Maven 模块与包结构（`package-info.java`），尚无 Controller、Service、Mapper、数据库访问、接口契约或单元测试。
- 相关文档：需求 [`docs/requirements/modules/m2-classroom.md`](../requirements/modules/m2-classroom.md)；集成 [`docs/requirements/integrations/`](../requirements/integrations/)；表设计 [`docs/database-design/`](../database-design/)；前端进展 [`docs/frontend/m2-classroom.md`](../frontend/m2-classroom.md)。

## 模块位置与依赖

- Maven 模块：`backend/m2-classroom`，包名 `com.campus.m2`。
- 依赖：`common`。
- 负责组：M2 组。
- 当前源码：仅 `backend/m2-classroom/src/main/java/com/campus/m2/package-info.java`。

## 当前状态说明

- 业务范围（整教室申请、多级审批、驳回、撤销、超时自动撤销、占用与释放）尚未开始后端实现。
- 数据库表设计已完成，对应 V1 脚本中的 7 张 `m2_*` 表，但尚无 Java 访问代码。
- OpenAPI 契约尚未建立；前端 `src/api/m2-classroom.js` 路径为联调占位约定，真实模式不可用。
- 前端 4 个页面雏形（发起申请、我的申请、审批中心、审批规则）目前仅 mock 演示；申请页在真实模式下会读取 `d-space` 空间列表与 `d-rbac` 院系列表。

## 后续依赖

- 跨模块链路：M2 → D（身份权限、空间主数据）；M2 → M1（整教室占用与解除）。
- 需先确认 OpenAPI 契约、审批状态机与超时任务设计，再实现接口与测试。

## 测试与验证

- 无单元测试、无接口集成测试。
- CI 中仅随 `mvn verify` 编译通过。

## 待办与缺口

- 建立 M2 OpenAPI 契约与集成需求确认。
- 实现教室申请、多级审批、驳回、撤销、超时自动撤销、占用/释放及审批规则管理接口。
- 接入 D 身份权限与空间主数据、M1 占用与解除链路。
- 补齐单元测试与集成测试并纳入 CI。
