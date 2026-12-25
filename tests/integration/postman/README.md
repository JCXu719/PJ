# Postman / Newman 接口集成测试

本目录存放公共层及业务模块的 Postman 集合与 Newman 运行说明。

## 1. D 公共层：空间与座位主数据（`d-space-seat`）

- 集合文件：`d-space-seat.postman_collection.json`
- 对齐版本：`docs/api/common-layer-D-space-seat.openapi.yaml`
- 覆盖范围：15 个接口共 42 条用例（空间管理、座位管理、开放时间配置、跨模块内部快照）。

## 2. 模块 M1：自习座位预约（`m1-seat`）

- 集合文件：`m1-seat.postman_collection.json`
- 对齐版本：`docs/api/module-M1-seat.openapi.yaml`
- 覆盖范围：11 个接口共 26 条用例（座位占用查询、创建预约与并发冲突、学生/管理员取消、教室每小时 6 位签到码、学生签到、信用与限制、运营统计、违约查询与超管误记更正）。

## 3. 使用 Newman 运行示例

先启动本地后端（默认 `http://localhost:8080`），通过 `POST /api/v1/auth/login` 获取管理员与学生 JWT 后执行：

```bash
npx newman run tests/integration/postman/d-space-seat.postman_collection.json \
  --env-var "baseUrl=http://localhost:8080/api/v1" \
  --env-var "adminToken=<ADMIN_JWT>" \
  --env-var "studentToken=<STUDENT_JWT>"

npx newman run tests/integration/postman/m1-seat.postman_collection.json \
  --env-var "baseUrl=http://localhost:8080/api/v1" \
  --env-var "adminToken=<ADMIN_JWT>" \
  --env-var "studentToken=<STUDENT_JWT>" \
  --env-var "otherStudentToken=<OTHER_STUDENT_JWT>"
```
