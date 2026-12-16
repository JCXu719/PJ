# Postman / Newman 接口集成测试

本目录存放公共层及业务模块的 Postman 集合与 Newman 运行说明。

## 1. D 公共层：空间与座位主数据（`d-space-seat`）

- 集合文件：`d-space-seat.postman_collection.json`
- 对齐版本：`docs/api/common-layer-D-space-seat.openapi.yaml`（`f0e3267`）及 `backend/d-space`（`b1260e7`）
- 覆盖范围：15 个接口共 42 条用例，涵盖：
  - 空间管理（登记、条件分页、详情、`viewMode=PUBLIC/ADMIN` 权限隔离、修改、状态流转）
  - 座位管理（单个/批量登记、插座条件分页查询、详情、属性修改、状态流转）
  - 开放时间配置（全量覆盖、单日多时段、时间区间与重叠校验）
  - 跨模块内部快照查询（`/internal/v1/rooms/{roomId}/snapshot`、`/internal/v1/seats/{seatId}/snapshot`）

## 2. 使用 Newman 运行

先启动本地后端（默认 `http://localhost:8080`），通过 `POST /api/v1/auth/login` 获取管理员与学生 JWT 后执行：

```bash
npx newman run tests/integration/postman/d-space-seat.postman_collection.json \
  --env-var "baseUrl=http://localhost:8080/api/v1" \
  --env-var "internalBaseUrl=http://localhost:8080" \
  --env-var "adminToken=<SUPER_ADMIN_OR_OPERATION_ADMIN_JWT>" \
  --env-var "studentToken=<STUDENT_JWT>"
```

若仅调试只读查询接口（如在公共审计尚未接入前），可通过 `--folder` 或在 Postman Runner 中单独勾选读用例执行；也可将 `baseUrl` 指向 Apifox 云端 Mock 进行契约冒烟。

## 3. 当前跨模块前置依赖说明

- **8 个写接口**（空间/座位/开放时间增改与状态变更）：当前等待 M3 组公共审计（`SpaceAuditPort` / `D-A-001`）及 M1 预约联动（`SpaceReservationPort` / `D-S-007/008`）装配接入；未装配前按规范返回 `503 AUDIT_UNAVAILABLE` / `503 M1_UNAVAILABLE`。
- **2 个内部快照接口**（`/internal/v1/.../snapshot`）：Service 层已实现，等待 RBAC/安全配置确定 `X-Internal-Token` 统一鉴权方案后补充 Controller。
