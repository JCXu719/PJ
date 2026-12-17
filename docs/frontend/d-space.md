# D-Space（前端）开发进展

- 更新时间：2026-12-16
- 当前状态：自习室管理与座位主数据两个管理页已完成并接入真实接口封装；已有 20 条前端自动化测试（`npm test`）。后端写接口依赖跨模块端口装配，未装配前真实模式写操作返回 503。
- 相关文档：需求 [`docs/requirements/common-layer/space-seat.md`](../requirements/common-layer/space-seat.md)；契约 [`docs/api/common-layer-D-space-seat.openapi.yaml`](../api/common-layer-D-space-seat.openapi.yaml)；后端进展 [`docs/backend/d-space.md`](../backend/d-space.md)。

## 页面与路由

| 路由 | 视图 | 可见角色 |
| --- | --- | --- |
| `/admin/rooms` | `views/RoomAdminView.vue`（自习室管理） | `CLASSROOM_ADMIN`、`OPERATION_ADMIN`、`SUPER_ADMIN` |
| `/admin/room-seats` | `views/SeatAdminView.vue`（座位主数据） | `CLASSROOM_ADMIN`、`OPERATION_ADMIN`、`SUPER_ADMIN` |

## 已实现功能

### 自习室管理（`RoomAdminView.vue`）

- 空间列表按条件查询（名称关键字、空间类型等），支持分页与筛选条件重置。
- 空间详情抽屉：读取汇总信息（容量、座位数、开放时间等），支持查看与编辑。
- 登记/编辑空间（名称、展示编号、校区、楼宇、楼层、类型、所属院系、容量），支持显式清空可空字段。
- 空间状态流转：恢复（NORMAL）、停用、注销（二次确认并填写原因）；按角色控制可见操作（ROOM 授权的教室管理员仅允许改名称、管理开放时间与座位，不能登记或注销）。
- 开放时间配置：按星期维护多时段，支持快捷预设（如工作日/全周 08:00–22:00 一键填充已有星期）、排序与校验（跨日、重复、启用时段重叠、禁用时段不计入重叠），全量保存且保留秒与启用状态。
- 请求竞态保护：旧请求迟到不能覆盖最新选择；视图卸载后不再回填或发起请求。

### 座位主数据（`SeatAdminView.vue`）

- 按空间查询座位列表，支持按座位编号搜索、固定插座/移动导轨插座独立筛选与条件重置。
- 展示座位属性徽标（插座类型、状态等）。
- 单个登记座位与批量登记：支持前缀、起始编号（保留前导零）、数量（1–200）及插座属性，提供实时批量预览（超长列表截断展示首尾样本）。
- 修改座位属性、快速切换状态（停用/恢复）、注销（需原因并二次确认）；处理 409 冲突与重复提交保护，刷新失败时给出提示。

### 支撑模块

- `model.js`：权限判断、请求体构造、批量编号与开放时间预设、时段校验、`collectPages` 跨页收集（按首屏总数限制请求次数并检测数据变化）。
- `admin.js`：`useQuery`（仅最新请求可写回数据/错误/loading）、`useSave`（防重复提交、成功后刷新失败提示）、`confirmStatus`（状态变更确认与原因校验）。

## 数据接入

- 页面直接调用 `src/api/d-space.js`，共 13 个请求函数，与契约逐项对齐：
  - 空间：`listRooms`、`getRoom`、`createRoom`、`updateRoom`、`updateRoomStatus`；
  - 座位：`listSeats`、`getSeat`、`createSeat`、`batchCreateSeats`、`updateSeat`、`updateSeatStatus`；
  - 开放时间：`listOpeningTimes`、`replaceOpeningTimes`。
- 管理视角请求携带 `viewMode: 'ADMIN'`；OpenAPI 契约中的 2 个 `/internal/v1/.../snapshot` 接口属于后端内部调用，前端不使用。
- Mock 模式由 `src/api/mock/d-space.mock.js` 模拟契约行为（权限范围、校验、幂等、注销冲突、整周替换、批量原子性等），与真实后端共用同一套页面代码。
- 其他模块复用：M1 的 `SeatSearchView`、`CheckinCodeView`、`SeatAdminView` 读取 d-space 真实主数据接口，已修正为公开/管理视角正确传参并用 `collectPages` 翻页；M2 `ApplyView` 共用 `listRooms` 与 D-RBAC 的 `listDepartments`。

## 自动化测试

- 入口：`npm test`（`node --test src/modules/d-space/admin.test.js`），共 20 条用例，基于 Vite SSR 加载真实页面 setup 与 mock 适配器，不监听端口、不依赖后端。
- 覆盖：13 条外部路径与参数兼容、Mock 权限/分页/编号/插座字段校验、批量原子性、开放时间校验与预设、空间类型筛选与详情抽屉、座位编号搜索与批量预览、筛选重置与插座独立筛选、ROOM 角色权限限制、请求竞态与卸载保护、M1 页面 ADMIN 视角与翻页。
- CI 已执行 `npm test` 后再执行生产构建与 mock 关闭检查。

## 待办与缺口

- 后端 8 个写接口（空间/座位/开放时间登记、修改、状态流转、开放时间替换）依赖公共审计端口 `SpaceAuditPort` 与 M1 预约联动端口 `SpaceReservationPort` 的生产适配器；未装配前真实模式下写操作返回 503 `AUDIT_UNAVAILABLE` / `M1_UNAVAILABLE`，页面会展示错误。
- 后端分页上限 100 的限制在页面中通过 `collectPages` 处理；当数据超过首屏总数或查询期间数据变化时会提示刷新重试。
- Mock 数据在浏览器内存中，刷新即重置；前端测试为 Node 环境下的组件逻辑测试，未覆盖真实浏览器 E2E。
