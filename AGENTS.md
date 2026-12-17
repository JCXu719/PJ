# 校园资源服务平台 项目级规则文件（AGENTS.md）

本文件是项目的统一开发约束，适用于所有开发者、AI 编程助手和自动化工具。

本文件只记录已确认、跨任务稳定的工程规则；模块功能、状态机、接口字段和跨模块调用时序以 `docs/` 为准。

## 1. 范围与优先级

- 项目名称：校园资源服务平台。
- 业务范围：M1 自习座位预约、M2 整教室预约与审批、M3 物业报修，以及 D 公共层（RBAC 身份与权限、空间与座位主数据、通知与操作审计）。
- 产品形态：网页 Web 应用；学生端、教师端、管理员端共用一个 Vue 工程，通过路由、布局和角色权限区分。
- 人类负责需求确认、架构决策、代码评审和最终验收；AI 负责方案辅助、代码实现、测试生成、文档维护和风险提示，不替人类做最终决策。

规则优先级：

1. 当前任务中由人类明确提出、且不与已确认需求冲突的要求。
2. 任务书和已确认的需求文档。
3. 本文件的项目级约束。
4. 其他 `docs/` 文档中的设计说明。

发生冲突时不得自行猜测，应停止实现，指出冲突并等待人工确认。

## 2. 技术栈

| 领域 | 技术 | 基线 |
| --- | --- | --- |
| 前端 | Vue 3 + Element Plus + Vite + Vue Router + Pinia | Node.js 22，使用 `npm` 和锁文件 |
| HTTP 请求 | Axios | 统一封装 `baseURL`、超时和 `Authorization` |
| 后端 | Spring Boot 3.3.5 + Java 17 LTS | Maven 3.9+ |
| 持久层 | MyBatis 3.0.3 | Spring Boot Starter |
| 数据库 | MySQL 8.0 | 开发、测试和生产统一 |
| 身份认证 | Spring Security + JWT（目标） | 登录认证和 RBAC 由 D 公共层统一提供；当前骨架仅放行健康检查 |
| API 文档 | OpenAPI 3.0 | 契约按模块/公共层拆分存放于 `docs/api/` |
| 数据库迁移 | Flyway 10（容器） | 版本化迁移，独立于应用启动 |
| 定时任务 | Spring Scheduling | 超时、提醒和自动撤销 |
| 后端测试 | JUnit 5 + Mockito | 单元测试和必要的集成测试 |
| 接口测试 | Postman / Newman | 集合纳入版本管理 |
| 容器化 | Docker + Docker Compose | 开发与生产两套编排 |
| CI/CD | GitHub Actions + 华为云 SWR + 华为云 ECS | 构建、测试、镜像推送和自动部署 |
| 版本管理 | Git + GitHub | 功能分支、PR、评审和 tag |

## 3. 架构与仓库结构

### 3.1 架构约束

- 前端和后端分离。
- 后端采用模块化单体：`d-rbac`、`d-space`、`d-notify-audit`、`m1-seat`、`m2-classroom`、`m3-repair` 和 `common` 是 Maven 模块，`app` 是唯一启动模块。
- 不为每个模块单独启动后端进程；不引入网关、注册中心或消息队列等额外基础设施。
- `common` 是共享代码库，不是独立业务服务，不承载某个模块的完整业务流程。
- 模块之间不得直接访问对方的数据库表；跨模块操作通过公开接口或内部服务接口完成。
- 对外接口使用 `/api/v1/...`；内部接口使用 `/internal/v1/...`，不得暴露给公网。
- 前端只有一个 Vue 工程，学生端、教师端和管理员端通过路由、布局和角色权限区分，并共用同一套构建和发布流程。
- 生产环境只由前端 Nginx 对外提供 80 端口；后端绑定 `127.0.0.1:8080` 供本机健康检查，容器网络内由 Nginx 代理；MySQL 不暴露公网端口。
- 生产镜像由 CI 构建并推送到华为云 SWR，服务器只拉取运行，不在服务器上编译。
- 架构、模块边界或公共层职责发生变化时，必须更新 ADR。

### 3.2 目录结构

以下只列出系统的总体框架和关键目录，不展开具体源码文件；`node_modules/`、`target/`、`dist/` 等生成物不列入。`#` 后为职责注释。

```text
campus-resource-platform/
├── AGENTS.md                              # 项目级开发约束和协作规则
├── README.md                              # 项目说明和常用命令
├── .gitignore                             # Git 忽略规则
├── .github/workflows/                     # CI 与部署流水线
├── docs/
│   ├── requirements/                      # 模块、公共层和跨模块集成需求
│   ├── decisions/                         # 团队分工、公共层归属等 ADR
│   ├── database-design/                   # 模块和公共层数据表设计
│   ├── api/                               # 模块和公共层 OpenAPI 契约
│   ├── frontend/                          # 前端总体设计：运行模式、目录、路由、权限与数据接入
│   └── backend/                           # 后端总体设计：模块边界、请求链路、认证授权与数据访问
├── frontend/                              # 单个 Vue 3 前端应用，承载学生端、教师端和管理员端
│   ├── package.json                       # 前端依赖和构建脚本
│   └── src/
│       ├── api/                           # Axios 请求、错误、鉴权封装和开发用 mock 适配器
│       ├── components/                    # 跨页面复用组件
│       ├── constants/                     # 角色、演示账号等前端常量
│       ├── layouts/                       # 三端共用布局
│       ├── modules/                       # 按后端模块划分的路由、页面和演示服务
│       ├── router/                        # 页面路由和角色访问控制
│       ├── stores/                        # 登录状态和共享前端状态
│       ├── styles/                        # 设计变量与基础样式
│       ├── utils/                         # 日期等通用工具
│       └── views/                         # 登录、注册、错误页和三端工作台
├── backend/
│   ├── pom.xml                            # Maven 聚合和依赖版本管理
│   ├── common/                            # 跨模块共享代码库，不是独立服务
│   ├── d-rbac/                            # D 公共层 RBAC 身份与权限模块
│   ├── d-space/                           # D 公共层空间与座位主数据模块
│   ├── d-notify-audit/                    # D 公共层通知与操作审计模块
│   ├── m1-seat/                           # M1 自习座位预约模块
│   ├── m2-classroom/                      # M2 整教室预约与审批模块
│   ├── m3-repair/                         # M3 物业报修模块
│   └── app/                               # 唯一 Spring Boot 启动模块
├── database/
│   ├── migration/                         # Flyway 版本迁移
│   └── seed/                              # 幂等种子数据
├── deploy/                                # 开发/生产 Compose、Dockerfile 和 Nginx 配置
└── tests/
    ├── integration/                       # 接口和跨模块集成测试
    └── e2e/                               # 可选端到端测试
```

AI 不得自行新增顶层目录。确有必要时，先说明用途和影响，并等待人工确认。新增业务模块、跨模块目录或改变上述职责边界时，还必须同步更新相关 ADR。

### 3.3 当前实现状态（截至 2026-12-16）

| 范围 | 当前状态 |
| --- | --- |
| 前端 | 三端路由、共用布局、Axios 封装、Pinia 登录状态和六个模块的业务页面已完成雏形。D-RBAC 登录/注册/个人中心/用户与角色管理、D-Space 自习室与座位管理、D-Notify/Audit 通知与审计、M3 物业报修已接入真实后端；其中 D-Space 写接口依赖公共审计与 M1 预约联动端口装配，M3 已接入 M1 维修限制服务。M1、M2 仍使用 mock/演示数据，真实接口为占位路径。`d-space` 有 20 条前端自动化测试（`npm test`）。 |
| 后端 | 模块化单体骨架已建立；`app` 提供 `/api/v1/health` 和 `/actuator/health`；`common` 提供统一错误与分页；`d-rbac` 已实现注册、登录、退出、个人信息、用户管理、角色分配和院系查询；`d-space` 已实现空间、座位、开放时间管理与资源状态流转；`d-notify-audit` 已实现通知发送/重试、通知与审计查询及内部写入接口；`m3-repair` 已实现报修、派单、维修、超时升级、验收评价及资源联动；`m1-seat` 仅有供 M3 使用的维修限制服务，预约主流程未实现；`m2-classroom` 仅有包结构。 |
| 认证授权 | Spring Security + JWT 已落地：无状态鉴权、每请求重载角色；退出令牌写入进程内黑名单（多实例部署前必须替换为共享存储）；`/internal/v1/notifications`、`/internal/v1/audit-logs` 使用 `X-Internal-Token` 按来源模块校验（`D_INTERNAL_<SOURCE>_TOKEN`）；d-space 通过本机回环 HTTP 调用 RBAC `/auth/me` 与 `/departments` 获取视角与院系信息，业务授权在 Service 层判断。 |
| 数据库 | M1、M2、M3 和 D 的数据表设计文档已完成；`database/migration/V1__init_schema.sql` 已合并全量建表脚本（D 公共层、M1、M2、M3 共 29 张表），`V2__notification_submission.sql` 新增通知提交幂等表 `d_notification_submission`，已在 CI 临时 MySQL 8.0 通过重放验证；`R__init_sys_role.sql` 预置 7 个系统角色，`R__init_demo_user.sql` 预置 7 个院系和 11 个演示账号，`R__init_sys_user_role.sql` 预置这些账号的角色绑定。 |
| API 契约 | 公共层 D 的三份 OpenAPI 契约已建立：`docs/api/common-layer-D-rbac-auth.openapi.yaml`、`common-layer-D-space-seat.openapi.yaml`、`common-layer-D-notify-audit.openapi.yaml`；M3 模块契约 `docs/api/module-M3-repair.openapi.yaml` 已建立；M1、M2 模块契约待补充。 |
| 部署 | 本地编排可启动 MySQL、Flyway、后端和前端；生产编排从 SWR 拉取镜像，CI 在 `main` 推送后自动部署到 ECS。 |
| 测试 | 后端单元测试：`d-rbac` 52 个、`d-space` 115 个、`d-notify-audit` 4 个、`m3-repair` 4 个，`app` 1 个健康检查；前端 `d-space` 20 条测试（`npm test`）。接口集成材料：`tests/integration/postman/d-space-seat.postman_collection.json`（42 条用例）和 `tests/integration/m3-repair/local_smoke.py`（本地冒烟脚本）；`tests/e2e/` 仍为占位，接口集成自动化尚未纳入 CI。 |

各模块前后端开发进展分别见 `docs/frontend/<module>.md` 与 `docs/backend/<module>.md`；前端和后端的总体设计分别见 `docs/frontend/README.md` 和 `docs/backend/README.md`。目录结构、运行模式、模块边界、请求链路或认证授权方式变化时，必须同步更新对应文档和模块进展文档。

## 4. 模块边界与决策

模块职责、需求编号和验收标准已经记录在 `docs/requirements/`，实现和评审以这些文档为准。

| 模块 | 已确认职责 | 主要文档 |
| --- | --- | --- |
| M1 | 自习室与座位查询、座位预约、签到、违约记录和历史复用 | `docs/requirements/modules/m1-reserve.md` |
| M2 | 整教室申请、多级审批、驳回、撤销、超时自动撤销、占用与释放 | `docs/requirements/modules/m2-classroom.md` |
| M3 | 故障上报、派单、维修、超时升级、完工验收、评价和维修资源联动 | `docs/requirements/modules/m3-repair.md` |
| D | RBAC 身份与权限、空间与座位主数据、通知服务与操作审计 | `docs/requirements/common-layer/` |

公共层 D 的能力归属按 ADR 执行：

| 公共能力 | 负责组 |
| --- | --- |
| RBAC 身份与权限 | M2 组 |
| 空间与座位主数据 | M1 组 |
| 通知服务与操作审计 | M3 组 |

归属依据和成员名单见 `docs/decisions/02-common-layer-ownership.md`。

新增或调整模块功能时，必须同步更新对应需求、集成和数据库设计文档；未记录、未确认的内容不得直接实现。

公共层实现约束：

- `common` 只放共享 DTO、异常、统一返回和真正跨模块复用的通用组件。
- 具体业务规则和模块专属组件由负责该能力的模块实现；只有共享接口和通用组件进入 `common`。
- 不得为了“公共层”创建一个没有明确业务负责人的独立服务。

## 5. 跨模块集成原则

已确认的跨模块链路记录在 `docs/requirements/integrations/`：

- M1 ↔ D：身份权限、空间与座位主数据、通知、操作审计。
- M2 → D：身份权限、空间主数据；M2 → M1：整教室占用与解除。
- M3 → D：身份权限、空间主数据、通知、操作审计；M3 → M1：维修下架与恢复。
- M2 与 M3 不直接互调；维修对教室的影响通过 M1 的可用性判断体现。

所有跨模块设计都必须遵守：

- 操作必须可追溯、幂等，并明确失败、超时、重试和回滚行为。
- 内部调用必须采用服务间鉴权或受控网络访问。
- 跨模块链路必须有集成测试，测试不得 mock 掉被测模块的业务逻辑。
- 契约确认前，不得自行假设接口字段、状态枚举或调用时序并开始实现。

## 6. API、数据库与迁移

### 6.1 API

- 对外接口和跨模块内部接口均使用 OpenAPI 维护，契约按模块/公共层拆分存放于 `docs/api/`；代码和文档必须同步更新。
- 当前已建立公共层 D 的三份契约：RBAC 身份与权限、空间与座位主数据、通知与操作审计；M3 模块契约 `docs/api/module-M3-repair.openapi.yaml` 已建立；M1、M2 模块契约待补充。
- 公共层契约的公共约定：成功直接返回业务 JSON；分页响应统一 `{ items, page, size, total }`；错误响应返回对应 HTTP 4xx 和稳定业务错误码 `{ code, message, timestamp, path }`（参数错误附带 `fieldErrors`），不得返回堆栈、SQL 或内部路径；`/internal/v1` 接口使用 `X-Internal-Token` 服务间鉴权。
- 新增或修改接口时，必须覆盖成功、参数错误、权限不足和关键业务冲突。

### 6.2 Flyway

- 迁移脚本统一放在 `database/migration/`。
- 版本迁移命名格式为 `V<n>__<description>.sql`。
- 已经执行过的迁移脚本禁止修改或删除，结构变化必须新增更高版本的脚本。
- 种子数据使用可重复迁移 `R__<description>.sql`，并且必须幂等。
- 从空库启动时必须能按顺序重放到最新版本。
- 禁止手工修改数据库结构；临时排查也必须最终落实到迁移脚本。
- 首个版本迁移 `V1__init_schema.sql` 已覆盖 D 公共层、M1、M2、M3 的全部建表脚本（29 张表），已执行后禁止修改；后续结构变化必须新增更高版本脚本，并与对应数据表设计文档同步提交。`V2__notification_submission.sql` 新增 `d_notification_submission` 表，用于通知提交幂等去重。
- 预置种子由 `database/seed/` 下的三个可重复迁移提供：`R__init_demo_user.sql`（7 个院系、11 个演示账号）、`R__init_sys_role.sql`（7 个系统角色）和 `R__init_sys_user_role.sql`（账号角色绑定）；使用固定 id 和幂等写法，并注意 Flyway 按描述字母序执行带来的依赖顺序。Flyway 已同时扫描 `migration/` 和 `seed/`，重复迁移随 `migrate` 自动执行。
- 在 CI、测试和生产环境中，迁移必须由独立 Flyway 容器在应用启动前执行，不能依赖应用实例自行迁移。
- 数据库和应用的发布、回滚方式必须在部署 ADR 中明确；部署 ADR 尚未建立，是当前已知缺口。

### 6.3 数据

- 表名、字段名使用小写 `snake_case`。
- 关键业务表必须包含创建时间、更新时间；状态变化必须保留审计信息。
- 重要查询字段必须有索引，索引设计随迁移脚本提交。

## 7. 人机协作规范

### 7.1 任务委派

向 AI 下达开发任务时，至少提供：

| 项目 | 内容 |
| --- | --- |
| 任务背景 | 所属模块、相关需求编号和业务背景 |
| 开发目标 | 本次需要实现的具体功能 |
| 修改范围 | 允许修改的目录、模块和文件 |
| 不做事项 | 本次明确不允许改动的内容 |
| 约束条件 | 技术栈、接口契约和数据库约束 |
| 验收标准 | 功能完成后应满足的可观察条件 |
| 测试要求 | 必须通过的成功、失败、权限和边界场景 |

### 7.2 AI 工作流程

- 开始前阅读本文件、相关需求、ADR、接口契约、前端/后端总体设计（`docs/frontend/README.md`、`docs/backend/README.md`）和现有代码。
- 非琐碎任务（涉及多个文件、数据库、接口、跨模块、公共层或部署）先说明方案、影响面、拟修改文件和验证方式。
- 涉及数据库、跨模块、公共层、部署、鉴权或新增接口的任务，必须等待人工确认后再编码。
- 修改保持小而聚焦，不得顺手重构无关模块。
- 完成后报告修改文件、关键决策、测试结果、剩余风险和回滚影响。
- AI 不得在未获明确授权时提交、推送或合并到 `main`；人工必须在验收后提交或批准 PR。
- AI 不得自行修改本文件、架构决策或模块边界；需要修改时先提出理由并等待人工确认。

### 7.3 质量与记录

- AI 生成的业务逻辑必须由人工对照需求、接口和边界条件审查。
- 测试必须验证真实业务结果、数据库状态或接口响应，不得只断言“没有抛异常”。
- 每项重要任务必须记录需求编号、方案选择理由、实际变更、人工发现的问题和最终测试结果。
- 决策记录写入 `docs/decisions/`，任务结果同步写入 PR 描述或需求文档；不得只依赖聊天记录。

## 8. Git 与代码评审

### 8.1 分支

- `main` 必须保持可构建、可测试、可部署。
- 禁止直接向 `main` 提交。
- 所有变更通过功能分支和 Pull Request 合并。
- 分支命名：
  - `feat/m1-*`、`feat/m2-*`、`feat/m3-*`：模块功能。
  - `feat/d-*`：公共层能力，PR 中必须注明负责组。
  - `fix/*`：问题修复。
  - `docs/*`：文档修改。
  - `ci/*`：流水线修改。
  - `chore/*`：工程维护。

### 8.2 PR 门禁

- PR 至少由一名非作者人工审核。
- 涉及跨模块、公共层或数据库 schema 的 PR，必须由受影响模块的负责人参与评审。
- CI 未通过时禁止合并。
- 冲突由人工处理，不得让 AI 自动合并。
- PR 描述必须说明变更目的、需求编号、测试结果、数据库影响和回滚影响。

### 8.3 提交与版本

统一使用 Conventional Commits：

```text
<type>(<scope>): <description>
```

`scope` 可省略；`description` 前可附加 gitmoji，例如 `fix: :bug: 修正部署检查`。

允许的 `type`：`feat`、`fix`、`test`、`docs`、`refactor`、`chore`、`ci`、`build`。

推荐 `scope`：`m1`、`m2`、`m3`、`d`、`frontend`、`db`、`deploy`、`docs`、`ci`。

可部署版本使用 `v<major>.<minor>.<patch>` tag，例如 `v0.1.0`。tag 必须指向经过评审且能够通过部署流程的提交。

## 9. 测试与验收

- 后端核心业务逻辑必须有 JUnit 5 单元测试。
- 每个对外业务接口至少覆盖成功、参数错误、权限不足和关键业务冲突场景。
- 跨模块链路必须有集成测试，测试必须调用真实接口，不得 mock 掉被测逻辑。
- 前端至少执行 `npm test`（现有自动化测试）、生产构建和关键流程手工验收；自动化 E2E 测试为可选扩展。
- Postman 集合放在 `tests/integration/`，需要自动执行时使用 Newman。
- 每次修复缺陷都必须增加能够复现问题的测试。
- 对关键业务测试至少进行一次故障注入验证，确认测试不是空测试。

完成一项功能至少满足：

- 需求编号和验收标准已记录。
- 代码、测试、相关迁移脚本和接口文档已同步。
- 相关单元测试和集成测试通过。
- 涉及前端时构建通过。
- 人工审查完成。
- 没有提交密钥、调试代码或无关文件。

## 10. CI/CD 与部署

### 10.1 CI

每次 push 和 Pull Request 自动执行 `.github/workflows/ci.yml`：

1. 后端：Java 17 + Maven，执行 `mvn -B -f backend/pom.xml verify`。
2. 前端：Node.js 22，执行 `npm ci`、`npm test`（当前覆盖 d-space）和生产构建，并校验生产构建关闭 mock、不含 mock 演示数据。
3. 数据库：在临时 MySQL 8.0 上执行 Flyway 重放 `database/migration/` 全部脚本（当前含 `V1__init_schema.sql`、`V2__notification_submission.sql`）及 `database/seed/` 可重复迁移。
4. 集成测试和冒烟测试：待纳入 CI；当前提供 `tests/integration/postman/d-space-seat.postman_collection.json` 与 `tests/integration/m3-repair/local_smoke.py` 供本地或手工执行。

任一 job 失败，`deploy` job 不得执行。

### 10.2 测试与联调环境

- 当前只有一个 ECS 环境。`main` 推送后，`deploy` job 自动构建并推送镜像、通过 SSH 登录服务器执行 `git pull`、用生产 Compose 拉取并启动。
- 部署后必须等待 `/actuator/health` 返回 `UP`，最长 5 分钟；超时即判定部署失败。
- 一次部署必须覆盖前端、后端；数据库迁移由 Flyway 容器在应用启动前执行。
- `deploy-test.yml` 目前只校验 Compose 配置，尚未部署独立测试环境；`deploy-prod.yml` 目前只是人工发布占位。
- 独立测试环境落地前，`main` 自动部署失败即视为本次发布失败，不得手工跳过健康检查。

### 10.3 生产环境

- 生产发布必须通过人工审批触发；在 `deploy-prod.yml` 完成真实发布配置前，`main` 自动部署只作为联调和验收环境。
- 发布前确认 tag、迁移脚本和发布说明。
- 镜像只按提交 SHA 打标签，不推送 `latest`；在服务器手动执行 Compose 时必须显式 `export TAG=<完整 SHA>`。
- 回滚当前以重新部署上一可用 SHA 镜像为主；正式回滚机制必须在部署 ADR 中确认。
- 部署后必须能说明当前运行的镜像 SHA。
- 同一环境同一时间只允许一个部署任务；部署期间暂停跨模块集成测试或使用明确的部署锁。

### 10.4 配置

- 后端 JWT 使用 `JWT_SECRET`（生产必须覆盖）和 `JWT_EXPIRES_IN`（秒，默认 7200）；仓库内默认值仅用于本地开发。
- 报修与通知相关配置：`M3_ATTACHMENT_DIR`（附件存储目录，默认 `./data/repair-attachments`）、`M3_CONTACT_KEY`（报修联系方式加密密钥，生产须独立配置）、`NOTIFY_MAIL_FROM` 及 `SPRING_MAIL_*`（通知邮件发送）、`D_INTERNAL_M1_TOKEN`/`D_INTERNAL_M2_TOKEN`/`D_INTERNAL_M3_TOKEN`/`D_INTERNAL_D_TOKEN`（内部接口按来源模块校验的 `X-Internal-Token`）。
- GitHub Actions 使用 GitHub Secrets 保存 `SWR_REGISTRY`、`SWR_USERNAME`、`SWR_PASSWORD`、`ECS_HOST`、`ECS_USER`、`ECS_SSH_KEY`。
- 服务器 `.env` 放在仓库根目录，包含 `MYSQL_*`、`SWR_REGISTRY`、`SWR_ORG` 等变量；`SWR_ORG` 必须与 CI 推送使用的镜像组织名一致。
- 仓库只提交 `.env.example`，不得提交真实 `.env`；`deploy/.env.example` 只作本地模板。
- Docker Compose 必须提供一条命令启动本地开发环境。
- 部署脚本、Compose 配置和 Nginx 配置必须纳入版本管理。

## 11. 安全与工程伦理

- 遵循最小权限原则，角色和接口权限必须有明确授权依据。
- 只收集完成业务所必需的学生信息，不在日志中输出密码、Token、完整个人信息或敏感请求体。
- 预约、审批、报修和状态变更必须保留可追溯的审计记录。
- 通知功能必须避免骚扰和越权推送，通知内容只包含必要信息。
- 处理个人信息、权限和审计相关功能时，必须在方案中说明潜在的隐私、公平性和滥用风险。
- 发现安全、隐私或权限设计问题时，应停止扩大实现范围并请求人工决策。

## 12. 例外处理

- 无法满足本文件要求的变更，必须先提出例外说明、风险、替代方案和影响范围。
- 例外经人工确认后，必须记录在 `docs/decisions/`。
- 未确认的例外不得进入 `main`。
