# D-RBAC（前端）开发进展

- 更新时间：2026-12-16
- 当前状态：登录、注册、个人中心、用户与角色管理页已完成，并已接入真实后端。
- 相关文档：需求 [`docs/requirements/common-layer/rbac-auth.md`](../requirements/common-layer/rbac-auth.md)；契约 [`docs/api/common-layer-D-rbac-auth.openapi.yaml`](../api/common-layer-D-rbac-auth.openapi.yaml)；后端进展 [`docs/backend/d-rbac.md`](../backend/d-rbac.md)。

## 页面与路由

| 路由 | 视图 | 可见角色 | 已实现功能 |
| --- | --- | --- | --- |
| `/profile` | `views/ProfileView.vue` | 所有登录用户 | 查看/修改个人资料、修改密码 |
| `/admin/users` | `views/UsersAdminView.vue` | `SUPER_ADMIN` | 用户分页查询与筛选、编辑资料、删除用户、角色分配、按角色/院系筛选 |
| `/login`、`/register` | `views/auth/LoginView.vue`、`RegisterView.vue`（共享层） | 公开 | 登录、注册（支持演示身份卡片快捷登录） |

## 数据接入

- 页面直接调用 `src/api/d-rbac.js`（注册、登录、退出、`/auth/me`、角色、院系、用户 CRUD、改密、角色查询与分配）。
- 真实模式对接 `backend/d-rbac` 已实现接口；Mock 模式由 `src/api/mock/d-rbac.mock.js` 在 Axios 层返回同构数据，支持本地切换 7 种演示身份。
- 全局登录状态保存在 `src/stores/auth.js`，Token 存于 `localStorage.cr_access_token`，由 `src/api/http.js` 注入 `Authorization`。

## 测试与验证

- 无模块专属前端自动化测试，依赖 `npm run build` 和手工验收；后端 `d-rbac` 有 52 个单元测试覆盖 JWT、过滤器、Service 与 Controller。
- `tests/integration/README.md` 记录了已按契约完成的手工联调场景，自动化用例与 Postman 集合待补。

## 待办与缺口

- 前端按“单主角色”处理（取 `roles[0]` 决定首页与导航），后端支持多角色，多角色菜单聚合尚需统一改造。
- Token 过期没有全局 401 自动跳转，需用户重新登录。
- 页面按钮级权限未统一封装。
- 用户管理/角色分配的前端自动化测试和集成自动化待补。
