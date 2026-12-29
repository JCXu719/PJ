# M2 整教室预约与审批

`app` 启动后扫描 `com.campus.m2`。接口定义见 [M2 OpenAPI](../api/m2-classroom.openapi.yaml)。持久化使用 MyBatis 和参数化 JDBC，复用 V1 的七张业务表。公共能力通过服务接口调用。

## M2-001、002、003、004

- ClassroomSubmissionAuthorization 与 ClassroomSubmission 从 D-RBAC 当前身份确定教师及院系。客户端不能指定申请人或授权范围。
- ClassroomAvailability 经 D-Space 的 ClassroomDirectory 读取校内公共教室和本院系教室。查询、提交与占用核对容量、启停状态、连续开放时间和 M1 限制。时间按北京时间同日整点解释。
- ClassroomSubmission 按指定教室且指定院系、仅指定教室、仅指定院系、全局的顺序匹配启用规则。相同最高优先级重复或节点缺少非本人审批人时返回 409。事务内写入申请、节点快照、日志与事件。重复请求返回已有申请，内容变化返回 409。
- ApplicationQueryService 在分页和计数之前按本人或当前审批授权过滤。无权访问的详情与不存在的详情统一返回 404。

## M2-009、010

ResourceSync 默认每 10 秒读取最多 50 项资源目标。M1ClassroomBridge 按 #31 提供的 Java 签名加载可选服务。未安装时不消费目标，申请仍可能到期撤销。发布前确认服务和 ClassroomDirectory.lockForReservation 同时存在，且 M1、M2 共用事务管理器。绑定后先验证测试申请达到已批准，再撤销确认已释放。

同步采用 REPEATABLE_READ（配合 M1 对重叠预约的范围锁），先锁申请并核对任务和申请的资源版本，再锁教室。占用成功与申请批准同事务提交。明确冲突关闭申请，短暂异常按 30 秒至 1 小时退避。m2.sync.alert-after 默认 3，到达阈值向全局运营管理员提交一次异常通知。管理员仅收到故障提示，不获得查看申请的权限。到期预约按左闭右开的时间区间结束。

## 测试与回滚

在独立空库加载 database/migration 与 database/seed，配置 DB_URL、DB_USERNAME、DB_PASSWORD 和 M2_TEST_DEMO_DB=true 后运行 `mvn -B -f backend/pom.xml verify`。M2SubmissionTest 同时覆盖未安装和已安装 M1 占用服务的情况，联调时须确认后者实际加载。禁止把测试指向共享环境。回滚时先暂停消费，核对待执行及失败目标，恢复上一版镜像。历史审批、事件和占用不会随代码回退而撤销。

## M2-005 多级审批通过

POST /api/v1/classroom-applications/{applicationId}/approve。成功返回 204，重复操作或旧版本返回 409。M2ActionTest 使用隔离数据库和真实 JWT。

## M2-006 审批驳回

POST /api/v1/classroom-applications/{applicationId}/reject。成功返回 204，重复操作或旧版本返回 409。M2ActionTest 使用隔离数据库和真实 JWT。

## M2-007 撤销本人申请

POST /api/v1/classroom-applications/{applicationId}/cancel。成功返回 204，重复操作或旧版本返回 409。M2ActionTest 使用隔离数据库和真实 JWT。

## M2-011 审批规则配置

ApprovalRuleController 提供列表、新增、编辑和启停。ApprovalRules 通过 D-RBAC 校验当前用户的全局管理角色、院系和审批人，通过 D-Space 的教室快照验证教室 ID。运行 M2RuleIntegrationTest 需要隔离 MySQL 及 M2_TEST_DEMO_DB=true。规则审计使用 M2-012 投递器。规则快照仅保留在 M2，公共审计记录规则 ID、操作人、范围、动作、版本与启停状态。

## M2-008

ApplicationExpiry 每 30 秒扫描待审批与资源确认中的到期申请，每批 100 条，每条独立事务。以数据库时间、状态和版本执行条件更新。异常回滚并在下轮重试。M2ExpiryTest 在隔离测试库运行。

## M2-012

ApplicationEvents.recordChange 由业务写事务调用。EventDelivery 每 15 秒领取最多 50 条，使用两分钟租约和尝试序号防止旧执行覆盖新结果。M2EventsTest 需隔离 MySQL 及 M2_TEST_DEMO_DB=true。提交、审批等入口由各功能接入。

## M2-001 至 M2-012 本地回归

在 Windows PowerShell 7 下准备 JDK 17、MySQL 8 命令行及服务端、Node 22、Chrome、playwright-core（可通过 NODE_PATH 指定），配置 JAVA_HOME 和本地种子密码环境变量 M2_DEMO_PASSWORD。先关闭 mock 构建 frontend/dist，再从仓库根目录执行以下命令。Jar 需同时含 M1 占用实现（本次为 #31 的 821ea84）和当前 M2。不要使用生产配置或真实邮件服务。

    ./tests/e2e/m2-local.ps1 -Jar <本地联调包路径>

脚本仅使用回环端口 33957 和 18317，创建临时空库，顺序执行迁移和种子，设置开放教室并以真实接口登录。通过 Chrome 操作规则、两级批准与撤销、驳回，验证重放和权限隔离，推进第三条申请到截止时间，断言 M1 释放、通知和审计结果。临时目录保留测试数据及日志便于排查。独立后端测试另覆盖规则版本冲突、超时竞争、审批期间出现的个人预约和投递确认丢失。
