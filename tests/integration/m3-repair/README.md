# M3 维修与公共通知审计联调

按照项目 README 构建后端并安装前端依赖。正常开发环境需要应用数据库迁移和种子数据，包含新增的 `V2__notification_submission.sql`。报修空间来自 D 公共层主数据。

`local_smoke.py` 使用 Python 3.11、MySQL 8、后端 JAR 和前端依赖，在回环地址启动 Spring Boot、Vite、临时 MySQL 与邮件接收器。Windows 下默认查找 MySQL Server 8.0 安装目录，可通过 `M3_TEST_MYSQL_BIN` 指定包含 `mysqld.exe` 的目录。后端使用 8080 端口。测试数据与附件写入临时目录，邮件仅发送到本机接收器。

```powershell
mvn -f backend/pom.xml verify
npm --prefix frontend ci
python tests/integration/m3-repair/local_smoke.py
```

## 运行配置

| 变量 | 用途 |
| --- | --- |
| `SPRING_MAIL_HOST`、`SPRING_MAIL_PORT`、`NOTIFY_MAIL_FROM` | 邮件服务器及发件地址。缺少配置时通知记为发送失败并可查询原因。 |
| `SPRING_MAIL_USERNAME`、`SPRING_MAIL_PASSWORD`、`SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH`、`SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE` | 按邮件服务要求设置鉴权和 TLS。 |
| `D_INTERNAL_M1_TOKEN`、`D_INTERNAL_M2_TOKEN`、`D_INTERNAL_M3_TOKEN`、`D_INTERNAL_D_TOKEN` | 对应来源模块的内部 HTTP 凭证。模块化单体内的 Java 服务调用复用应用事务。 |
| `M3_CONTACT_KEY`、`M3_ATTACHMENT_DIR` | 报修联系方式的独立加密密钥及附件存储目录。开发模式可沿用 JWT 密钥，部署时配置独立稳定密钥及持久目录。 |

## 验收清单

| 需求 | 联调验收点 |
| --- | --- |
| M3-001、M3-002 | 报修、同请求去重、无效空间座位拒绝、本人及授权范围内查询、附件隔离。 |
| M3-003、M3-004 | 派单、改派、非负责人拦截、M1 确认后开工、进度写入。 |
| M3-005、M3-009 | 超时升级去重、允许阶段撤销及权限控制。 |
| M3-006 至 M3-008 | 完工凭证、指定验收人、管理员接管、返修、一次有效评价。 |
| M3-010、M3-011 | 同一房间两张工单分别下架，只解除验收通过工单的限制；工单事件写入 D 并保存回执。 |
| D-N-001 至 D-N-003 | 多接收人、并发幂等、授权查询、注入邮件失败后按原键重发。 |
| D-A-001、D-A-002 | 内部调用鉴权、审计记录幂等、按授权范围与时间查询。 |

当前 `main` 基线中的 M1 预约提交、M2 最终审批和 M2 通知有效性复核服务仍待各负责组接入。M3 已通过 M1 的维修限制服务写入、解除工单限制。真实 M1/M2 业务入口接入后，仍需验证新座位预约和整室审批对维修限制的处理，以及 M2 自身失败通知的重发。
