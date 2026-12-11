# Frontend

校园资源服务平台前端：Vue 3 + Element Plus + Vite + Vue Router + Pinia + Axios。
单个工程承载学生端、教师端、管理员端，通过路由和角色权限区分。

## 快速开始

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173
npm run build      # 生产构建，输出 dist/
```

- 开发环境默认开启 mock（`.env.development` 中 `VITE_USE_MOCK=true`），无需启动后端即可切换全部页面。
- 生产构建默认关闭 mock（`.env.production` 中 `VITE_USE_MOCK=false`），请求走 `/api` 并由 Nginx 代理到后端。
- 需要联调 D 公共层时，将 `VITE_USE_MOCK` 改为 `false`（或 `VITE_USE_MOCK=false npm run dev`），请求会通过 Vite 代理访问 `http://localhost:8080`。

### 演示身份

mock 环境下首次进入会自动以学生身份登录，右上角盾牌按钮可切换 7 种角色。
所有演示账号密码均为 `Demo@123`，登录页也可直接点击身份卡片进入。
同一批账号已由 `database/seed/R__init_demo_user.sql` 预置到数据库。

| 角色 | 用户名 | 主要入口 |
| --- | --- | --- |
| 学生 STUDENT | student01 | 学生工作台、座位预约、我的报修 |
| 教师 TEACHER | teacher01 | 教师工作台、教室申请、我的报修 |
| 院系审批员 DEPARTMENT_APPROVER | approver01 | 审批中心（一级） |
| 教室管理员 CLASSROOM_ADMIN | classroom01 | 审批中心（二级）、完工验收、空间管理 |
| 运营管理员 OPERATION_ADMIN | ops01 | 运营工作台、派单、通知与审计、审批规则 |
| 维修人员 MAINTENANCE_WORKER | worker01 | 我的维修工单 |
| 超级管理员 SUPER_ADMIN | admin01 | 全部后台能力、用户与角色管理 |

## 目录结构

```text
src/
├── api/
│   ├── http.js                 # Axios 实例：baseURL、超时、Token、错误归一化
│   ├── d-rbac.js               # D 公共层真实接口封装（登录、用户、角色、院系）
│   ├── d-space.js              # D 公共层真实接口封装（空间、座位、开放时间）
│   ├── d-notify-audit.js       # D 公共层真实接口封装（通知、审计）
│   └── mock/                   # mock 适配器与内存数据，仅开发演示使用
├── components/                 # 跨模块复用组件（PageHeader、SurfaceCard、StatusTag 等）
├── constants/roles.js          # 7 个角色的编码、名称、演示账号与默认首页
├── layouts/                    # 三端共用布局与侧边栏、顶栏
├── modules/                    # 按后端模块划分的业务页面
│   ├── m1-seat/                # routes.js + views/ + service.js（演示数据层）
│   ├── m2-classroom/
│   ├── m3-repair/
│   ├── d-rbac/
│   ├── d-space/
│   └── d-notify-audit/
├── router/                     # 路由汇总与登录/角色守卫
├── stores/auth.js              # 登录状态、当前身份、角色切换与权限判断
├── styles/                     # 设计变量与基础样式（对齐 campus-resource-demo.html）
├── utils/date.js               # 日期、时段工具
└── views/                      # 登录、注册、错误页和三端工作台（非模块归属）
```

### 为什么按 modules 划分

前端目录与后端 Maven 模块一一对应，评审时“谁负责后端模块，谁负责对应前端目录”。
每个模块内部自带路由、页面和数据访问层，修改一个模块不需要理解其他模块。
工作台页面（`views/student|teacher|admin|worker`）是跨模块聚合页，因此留在 `views/`。

## 路由与导航约定

模块路由写在 `src/modules/<module>/routes.js` 并由 `src/router/index.js` 自动合并。
新增页面时按以下约定声明 `meta`：

```js
{
  path: '/seats',
  name: 'm1-seat-search',
  component: () => import('./views/SeatSearchView.vue'),
  meta: {
    title: '座位预约',
    module: 'M1',
    navGroup: '自习空间',   // 侧边栏分组，不写则不进入菜单
    navLabel: '座位预约',   // 菜单显示名
    icon: 'seat',
    navOrder: 10,           // 组内排序
    groupOrder: 1,          // 分组排序
    roles: ['STUDENT'],     // 留空表示所有登录用户可访问
  },
}
```

守卫规则：

- 未登录访问业务页 → 跳转 `/login?redirect=<原路径>`。
- 已登录但角色不在 `meta.roles` → 跳转 `/forbidden`，提示当前身份与目标路径。
- 侧边栏只渲染带有 `navGroup` 且当前角色可访问的路由。

新增路由时只需修改对应模块的 `routes.js`，不要改 `router/index.js`。

## 数据接入方式

### D 公共层

页面直接调用 `src/api/d-*.js`。`d-rbac` 的登录、注册、个人中心、用户与角色管理已接入真实后端；`d-space`、`d-notify-audit` 的前端请求已按 `docs/api/` 契约封装，但后端 Controller 尚未实现，联调模式下会返回接口错误或空数据。
mock 模式下由 `src/api/mock/` 拦截并返回内存数据，两种模式共用同一套页面代码。

### M1 / M2 / M3

页面统一通过各自模块的 `service.js` 访问数据：

- `VITE_USE_MOCK=true`：`service.js` 使用 `service.mock.js`，演示数据保存在页面内存中。
- `VITE_USE_MOCK=false`：`service.js` 使用 `service.real.js`，调用 `src/api/m1-seat.js`、`m2-classroom.js`、`m3-repair.js`。

M1–M3 的 OpenAPI 契约尚未建立，`src/api/m1-seat.js` 等文件中的路径是联调占位约定，不是已确认契约。契约确认后需在 `docs/api/` 补充契约，并同步调整 `service.real.js` 与对应 api 文件；页面组件无需改动。

## 团队协作方式

1. **按模块认领目录**：每人只负责 `src/modules/<module>/`、对应的 `src/api/<module>.js` 和必要的共享组件；跨模块改动先沟通。
2. **共享层只进通用能力**：`components/`、`utils/`、`styles/` 的修改需确认不会影响其他模块；业务专属组件放在模块目录内。
3. **页面开发顺序**：先声明 `routes.js` 占位路由 → 实现页面 → 接入数据；菜单和权限由 `meta` 自动生效。
4. **接口接入**：D 层严格按 `docs/api/` 契约；M1–M3 等契约确认后再实现 `api` 封装，禁止先行编造。
5. **样式约定**：优先使用 `styles/tokens.css` 中的变量和 `base.css` 中的通用类（`.surface`、`.metric`、`.filter-bar`、`.status-*`），保持与演示页一致。
6. **提交与评审**：遵循 `AGENTS.md` 的分支、Conventional Commits 和 PR 门禁；前端改动至少验证 `npm run build` 和相关角色页面。
7. **Demo 数据说明**：M1–M3 的 `service.js` 数据在刷新页面后恢复初始状态，这是演示层的预期行为，不作为缺陷处理。

## 已知限制

- D 公共层中只有 `d-rbac` 已落地后端，`d-space`、`d-notify-audit` 的前端请求已就绪但后端接口未实现。
- M1、M2、M3 的接口契约尚未建立，联调模式使用占位路径；后端接口完成前，相关页面会提示请求失败或展示空数据。
- mock 数据只保存在浏览器内存中，刷新或硬跳转会重置新增的预约、申请和工单。
- 当前构建会提示主 chunk 超过 500 kB，主要来自 Element Plus；后续可按需引入或拆分 chunk。
