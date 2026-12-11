# Backend

后端采用 Maven 多模块和模块化单体：

- `common`：跨模块共享契约和通用组件。
- `d-rbac`：D 基于 RBAC 的身份与权限。
- `d-space`：D 空间与座位主数据。
- `d-notify-audit`：D 通知服务与操作审计。
- `m1-seat`：M1 自习座位预约。
- `m2-classroom`：M2 整教室预约与审批。
- `m3-repair`：M3 物业报修。
- `app`：唯一启动模块。

当前 `d-rbac` 已按 OpenAPI 契约实现注册、登录、退出、个人信息、用户管理、角色分配和院系查询，并启用 JWT 鉴权；测试通过 `mvn verify` 执行。JWT 配置项为 `JWT_SECRET`（生产必须覆盖）和 `JWT_EXPIRES_IN`（秒，默认 7200）。其余业务模块只有包结构，需在需求与 ADR 确认后实现。

## Build

需要 JDK 17 和 Maven 3.9+：

```bash
mvn -f backend/pom.xml verify
```
