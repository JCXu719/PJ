# 前端总体设计

- 状态：与 `frontend/` 当前实现同步（2026-12-16）。
- 用途：帮助人类开发者与 AI 快速理解前端结构、数据接入方式和权限模型，安全地新增页面或接入真实接口。
- 相关文档：项目约束见根目录 `AGENTS.md`；业务需求见 `docs/requirements/`；接口契约见 `docs/api/`；后端实现见 `docs/backend/README.md`；各模块开发进展见 `docs/frontend/<module>.md`（`m1-seat.md`、`m2-classroom.md`、`m3-repair.md`、`d-rbac.md`、`d-space.md`、`d-notify-audit.md`）。

本文只描述总体设计，不重复需求细节和接口字段。需求与契约变化时，以对应文档为准；目录结构或数据接入方式变化时，必须同步更新本文。

## 1. 技术栈与运行模式

| 项目 | 选型 |
| --- | --- |
| 框架 | Vue 3（组合式 API，`<script setup>`） |
| 构建 | Vite 6，Node.js 22，`npm` + 锁文件 |
| UI | Element Plus 2（中文 locale） |
| 路由 | Vue Router 4，HTML5 History |
| 状态 | Pinia 2（当前只有登录状态一个 store） |
| 请求 | Axios 1，统一封装于 `src/api/http.js` |

前端只有一个工程，学生端、教师端、管理员端、维修端共用同一套路由、布局和构建产物，通过角色权限区分可见页面。

### 运行模式

| 模式 | 启动方式 | 数据来源 | 典型用途 |
| --- | --- | --- | --- |
| Mock（默认） | `npm run dev`，`VITE_USE_MOCK=true` | 前端内存演示数据 | 无后端时演示完整界面 |
| 联调 | `VITE_USE_MOCK=false npm run dev` | Vite 代理 `/api` → `http://localhost:8080` | 对接真实后端 |
| 生产 | `npm run build`，`.env.production` 固定 `VITE_USE_MOCK=false` | Nginx 将 `/api/` 代理到后端 | 部署运行 |

Mock 模式的两个约定：

- 首次进入自动以 `student01`（学生）身份登录，顶栏显示“演示数据”徽标，可在下拉菜单切换 7 种演示身份。
- 所有演示账号密码为 `Demo@123`，账号清单见 `src/constants/roles.js` 和 README。

**待实现功能不得破坏 Mock 演示效果**：页面只依赖统一的 service/API 层，不直接判断运行模式。

## 2. 目录结构与职责

```text
frontend/src/
├── api/                       # Axios 封装、按模块拆分的接口函数、Mock 适配器
│   ├── http.js                # baseURL、超时、Token 注入、响应/错误归一化
│   ├── <module>.js            # d-rbac、d-space、d-notify-audit、m1-seat、m2-classroom、m3-repair
│   └── mock/                  # D 层接口的 Axios 内存适配器（Mock 模式挂载）
├── components/                # 跨页面复用组件：PageHeader、SurfaceCard、StatusTag、AppIcon、EmptyState
├── constants/roles.js         # 7 个角色、演示账号、首页路径、演示密码
├── layouts/                   # MainLayout 及侧边栏、顶栏
├── modules/                   # 按后端模块划分的路由、页面和演示服务
│   └── <module>/
│       ├── routes.js          # 路由与导航元数据
│       ├── views/             # 页面组件
│       └── service*.js        # M1–M3 的 service 门面 + mock/real 双实现
├── router/                    # 路由聚合与全局守卫
├── stores/auth.js             # 登录状态、当前用户、角色判断、退出
├── styles/                    # 设计变量（tokens.css）与基础样式（base.css）
├── utils/                     # 日期、接口错误信息等工具
└── views/                     # 登录/注册、三端工作台和错误页
```

模块目录（`src/modules/`）与后端 Maven 模块一一对应：`m1-seat`、`m2-classroom`、`m3-repair`、`d-rbac`、`d-space`、`d-notify-audit`。新增页面应放入对应模块，不新增跨模块的“杂项”目录。

## 3. 启动与请求链路

```text
main.js
  ├─ createPinia()
  ├─ router（聚合各模块 routes）
  ├─ ElementPlus（zh-cn）
  └─ App.vue → MainLayout（登录后）/ 公开页面

页面组件
  └─ src/api/<module>.js  或  modules/<module>/service.js
       └─ src/api/http.js（baseURL=/api/v1，timeout=10s）
            ├─ Mock 模式：Axios Memory Adapter（src/api/mock）
            └─ 真实模式：Vite 代理 / Nginx → Spring Boot
```

`http.js` 的行为：

- 请求拦截器从 `localStorage.cr_access_token` 读取 Token，写入 `Authorization: Bearer <token>`。
- 响应拦截器直接返回 `response.data`，页面拿到的就是业务 JSON。
- 错误统一挂载 `message`、`code`、`fieldErrors`；页面通过 `utils/apiError.js` 的 `apiErrorMessage()` 展示可读信息。
- 当前没有全局 401 自动跳转：Token 过期时由接口报错，用户需重新登录（个人菜单“退出登录”）。

## 4. 路由、布局与导航

- 路由在 `src/router/index.js` 聚合：公开路由（登录、注册）+ `MainLayout` 下的工作台、六个模块路由、403 和 404。
- 页面组件全部懒加载。
- 侧边栏由路由 `meta` 自动生成，不维护独立菜单配置。

路由 `meta` 约定：

| 字段 | 含义 |
| --- | --- |
| `title` | 浏览器标题与顶栏标题 |
| `module` | 所属模块，如 `M1`、`D-RBAC` |
| `navGroup` / `navLabel` | 侧边栏分组名 / 菜单名；缺省则不出现在导航 |
| `navOrder` / `groupOrder` | 组内、分组排序 |
| `icon` | `AppIcon` 图标名 |
| `roles` | 允许访问的角色编码；缺省表示所有已登录用户 |
| `public` | 无需登录即可访问 |

守卫逻辑（`src/router/guards.js`）：

1. 设置 `document.title`。
2. 公开页直接放行。
3. 未登录跳转 `/login?redirect=<原路径>`。
4. 角色不匹配跳转 `/forbidden`。

## 5. 身份与权限模型

- 角色常量集中在 `src/constants/roles.js`：`STUDENT`、`TEACHER`、`DEPARTMENT_APPROVER`、`CLASSROOM_ADMIN`、`OPERATION_ADMIN`、`MAINTENANCE_WORKER`、`SUPER_ADMIN`。
- `stores/auth.js` 维护 `token`、`user`、`isMock`，派生 `roleCode`、`roleName`、`homePath`，提供 `canAccess(roles)`。
- **当前按“单主角色”处理**：`roleCode` 取 `user.roles[0].roleCode`。后端虽支持多角色，但前端导航与首页只认第一个角色；支持多角色需要统一改造菜单聚合和首页跳转。
- 登录、注册、个人信息、修改密码走真实接口；Mock 模式下由 Mock 适配器返回同构数据。
- Mock 角色切换只改变本地演示身份，不调用后端。

## 6. 数据访问分层

前端存在两种数据接入方式，新增代码必须沿用所在模块的方式，不得混用。

### 6.1 D 公共层：页面 → `api/` → `http.js`

适用于 `d-rbac`、`d-space`、`d-notify-audit`。页面直接调用 `src/api/d-*.js` 中的函数。Mock 模式下由 `src/api/mock/` 在 Axios 层模拟接口：

- `mock/index.js` 用 `mockRoute(method, pattern, handler)` 注册路由，支持 `{id}` 路径参数、`query`、`body` 和 `Authorization` 读取。
- 处理器抛 `mockError(status, code, message, fieldErrors)` 即可模拟标准错误响应；未注册接口返回 404 `MOCK_NOT_FOUND`。
- 三个 mock 文件在 `installMock(http)` 时动态导入，路由注册完成后才发起请求。

D-RBAC、D-Space、D-Notify/Audit 的后端接口均已实现，对应页面在真实模式下可直接联调；D-Space 的写接口依赖公共审计与 M1 预约联动端口装配，未装配前会返回 503（页面会展示接口错误）。Mock 模式下仍由 `src/api/mock/` 拦截并返回内存数据，两种模式共用同一套页面代码。

### 6.2 M1–M3：页面 → `service.js` → `service.mock.js` / `service.real.js`

适用于 `m1-seat`、`m2-classroom`、`m3-repair`：

```text
views/ → modules/<module>/service.js（按 VITE_USE_MOCK 选择实现）
          ├─ service.mock.js：模块内内存数据，模拟延迟与服务端行为
          └─ service.real.js：调用 src/api/<module>.js
```

- 页面只导入 `service.js`，不得直接导入 `service.mock.js` 或 `service.real.js`。
- `service.js` 只做转发，不写业务逻辑。
- 两种实现必须保持相同的函数签名、返回结构和状态枚举，保证切换模式时页面无感知。
- M3 已建立 OpenAPI 契约（`docs/api/module-M3-repair.openapi.yaml`）并完成后端实现，`service.real.js` 已接入真实维修接口与 D 通知审计；M1、M2 的契约尚未建立，接口路径仍是联调占位约定，真实模式不可用。
- M1–M3 中涉及空间与座位查询的页面复用 `src/api/d-space.js` 按契约读取真实主数据（管理视角需传 `viewMode=ADMIN`，并注意分页收集完整列表）。

## 7. 页面与角色对照

| 模块 | 路由前缀 | 页面 | 可见角色 |
| --- | --- | --- | --- |
| 工作台 | `/home/*` | 学生、教师、运营、维修工作台 | 对应角色 |
| M1 座位预约 | `/seats`、`/bookings`、`/checkin-code`、`/seat-admin`、`/seat-stats` | 座位检索、我的预约、签到码、预约管理、运营统计 | 学生 / 管理员等 |
| M2 教室预约 | `/classrooms/*` | 发起申请、我的申请、审批中心、审批规则 | 教师 / 审批员 / 运营管理员 |
| M3 物业报修 | `/repairs/*` | 故障报修、我的报修、派单、维修工单、完工验收 | 学生教师 / 管理员 / 维修人员 |
| D-RBAC | `/profile`、`/admin/users` | 个人信息、用户与角色管理 | 全体 / 超级管理员 |
| D-Space | `/admin/rooms`、`/admin/room-seats` | 自习室管理、座位主数据 | 教室管理员 / 运营管理员 / 超级管理员 |
| D-Notify | `/notifications`、`/admin/notifications`、`/admin/audit-logs` | 我的通知、通知记录、操作审计 | 全体 / 运营管理员 / 超级管理员 |

精确的路径、标题和角色以各模块 `routes.js` 为准。

## 8. UI 规范

- 设计变量在 `src/styles/tokens.css`，同时映射 Element Plus 主题变量（主色 `#155f4b`，强调色 `#eaa72d`）；不要在页面内写死颜色。
- `src/styles/base.css` 提供基础排版与容器样式。
- 跨页面组件：`PageHeader`（页头）、`SurfaceCard`（卡片容器）、`StatusTag`（状态标签）、`EmptyState`（空态）、`AppIcon`（图标）。新增通用视觉元素优先复用或扩展这些组件。
- 布局：`MainLayout` = 侧边栏 + 顶栏 + 内容区；960px 以下侧边栏转为抽屉。

## 9. 新增页面或接入真实接口的步骤

新增页面：

1. 在对应 `modules/<module>/views/` 创建组件。
2. 在同模块 `routes.js` 注册路由，填写完整 `meta`（标题、导航分组、排序、图标、角色）。
3. 侧边栏自动出现入口；如需新图标，在 `AppIcon` 中登记。
4. 数据访问按模块现有方式接入（D 层走 `api/`，M1–M3 走 `service.js`）。
5. 分别用 Mock 模式和真实模式验证；涉及按钮/表单时覆盖无权限、空数据、接口错误三种情况。

接入真实接口：

1. 先确认契约已存在于 `docs/api/`；契约未确认时不得把临时字段固化到页面。
2. 在对应 `api/<module>.js` 增加请求函数。
3. D 层页面直接替换调用；M1–M3 保持 `service.js` 签名不变，补充 `service.real.js`。
4. 同步更新 Mock 实现，保证演示模式仍可用。
5. 运行 `npm run build`，确认生产构建通过。

## 10. 已知缺口与约束

- M1、M2 的 OpenAPI 契约尚未建立，接口路径和字段是临时约定；对应后端也未实现，真实模式不可用。
- D-Space 后端写接口（空间/座位/开放时间的新增、修改与状态变更）等待公共审计和 M1 预约联动端口装配，真实模式下写操作返回 503；2 个内部快照接口尚未暴露为 HTTP 接口。
- M3 已接入真实后端，但 M1 预约主流程和 M2 最终审批尚未实现，跨模块联动仍需在 M1/M2 入口落地后联合验证。
- 前端自动化测试目前仅覆盖 `d-space`（20 条，`npm test`），其余模块依赖手工验收；CI 已执行 `npm test` 和生产构建检查。
- 权限仅控制路由与导航；页面内按钮级权限尚未统一封装。
- 顶部通知按钮暂为固定入口，未接入未读数。
- 演示数据保存在内存中，刷新页面后恢复初始状态。
- 生产构建必须关闭 Mock，且不得包含演示数据；修改 Mock 数据时注意 CI 的产物检查。

## 11. 模块开发进展

| 模块 | 进展文档 | 当前状态摘要 |
| --- | --- | --- |
| M1 座位预约 | [`m1-seat.md`](./m1-seat.md) | 5 个页面雏形完成，仅 mock/演示数据；真实接口为占位路径 |
| M2 教室预约 | [`m2-classroom.md`](./m2-classroom.md) | 4 个页面雏形完成，仅 mock/演示数据；真实接口为占位路径 |
| M3 物业报修 | [`m3-repair.md`](./m3-repair.md) | 5 个页面完成，已接入真实 M3 后端与 D 通知审计，保留 mock 演示 |
| D-RBAC | [`d-rbac.md`](./d-rbac.md) | 登录/注册/个人中心/用户与角色管理已接入真实后端 |
| D-Space | [`d-space.md`](./d-space.md) | 自习室与座位管理页已接入真实接口，20 条自动化测试；写接口受跨模块端口未装配影响 |
| D-Notify/Audit | [`d-notify-audit.md`](./d-notify-audit.md) | 通知记录、我的通知、操作审计页面已按真实接口封装，后端已实现 |
