# 通知服务、操作审计数据表设计

## 数据表总览

| 表名 | 中文名 | 主要用途 |
| --- | --- | --- |
| d_notification | 通知记录表 | 保存通知内容、接收人、发送结果及手动重发信息。 |
| d_audit_log | 操作审计表 | 保存关键操作的人员、业务对象、前后状态及结果。 |
| d_notification_submission | 通知提交凭据表 | 串行判定同一请求标识的内容与接收人集合。 |

使用 MySQL 8.0。下列“是否必填”表示数据库是否允许为空；标识、状态及时间由系统填写，不要求全部由用户输入。用户、院系、空间和业务对象均复用对应模块的数据，跨模块使用逻辑关联。时间统一使用服务端北京时间。

## （一）通知记录表 d_notification

**用途：** 统一保存 M1、M2、M3 及 D 的通知，支持发送结果查询和失败通知手动重发。每名接收用户对应一条通知记录。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 主键，通知记录唯一标识。 |
| request_key | VARCHAR(100) | 是 | 本次通知的请求标识；重复提交及重发时保持不变。 |
| source_module | VARCHAR(8) | 是 | 来源模块：M1、M2、M3 或 D。 |
| business_type | VARCHAR(32) | 是 | 业务对象类型，取值说明见下文。 |
| business_id | VARCHAR(64) | 是 | 来源业务记录的主键 ID，以字符串保存。 |
| receiver_id | BIGINT | 是 | 接收用户 ID，逻辑关联 sys_user.id。 |
| room_id | BIGINT | 否 | 关联空间 ID，空间相关通知必填，逻辑关联 d_room.id。 |
| department_id | BIGINT | 否 | 用于授权范围过滤的院系 ID；M2 申请使用提交时的申请人院系。 |
| notification_type | VARCHAR(64) | 是 | 通知类型，如预约提醒、审批结果、派单或验收通知。 |
| channel | VARCHAR(16) | 是 | 发送渠道，首版固定 EMAIL，表示邮件。 |
| content | VARCHAR(1000) | 是 | 通知正文，应包含必要的业务编号、位置或处理结果。 |
| status | VARCHAR(16) | 是 | 发送状态：PENDING、SENT、FAILED，默认 PENDING。 |
| error_message | VARCHAR(255) | 否 | 发送失败时必填，保存失败原因。 |
| sent_at | DATETIME | 否 | 成功发送时间；SENT 时必填，尚未成功时为空。 |
| retry_count | INT | 是 | 手动重发次数，默认 0，不小于 0；首次发送不计入。 |
| last_retry_at | DATETIME | 否 | 最近一次手动重发时间；发生重发后必填。 |
| last_retry_by | BIGINT | 否 | 最近一次手动重发的管理员 ID；发生重发后必填。 |
| created_at | DATETIME | 是 | 记录创建时间。 |
| updated_at | DATETIME | 是 | 发送结果或重发信息最后更新时间。 |

**状态取值：**

| 值 | 含义 | 填写要求 |
| --- | --- | --- |
| PENDING | 待发送 | 记录已创建，等待发送或正在处理重发。 |
| SENT | 已发送 | 发送成功，填写 sent_at，清空当前失败原因。 |
| FAILED | 发送失败 | 填写 error_message，供管理员查询处理。 |

**约束与索引：**

① id 为主键；(source_module, request_key, receiver_id) 联合唯一。同一通知向多人发送时，分别保存接收人；同一模块重复提交同一请求和接收人时返回原记录，不重复发送。相同标识但内容不同应拒绝。

② 不同审批节点、改派、返修或超时升级产生的新通知，使用新的请求标识。手动重发复用原记录，仅适用于 M2、M3 中发送失败且业务模块确认仍需发送的通知；M1 不自动重试，已发送成功的记录不重发。

③ 手动重发时增加 retry_count，并填写 last_retry_at、last_retry_by；每次重发另写操作审计，保留历史。通知发送失败不回滚已完成的预约、审批或工单处理。邮箱从公共用户信息查询，不在本表重复保存。

④ 建议建立 (source_module, business_type, business_id)、(status, created_at)、(receiver_id, created_at)、(room_id, created_at) 和 (department_id, created_at) 索引，支持业务关联、失败筛选及范围查询。

## （二）操作审计表 d_audit_log

**用途：** 统一保存各模块的关键操作。工单派单、改派、维修、验收、取消、超时升级以及通知重发等操作均可按业务编号查询。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 主键，操作记录唯一标识。 |
| request_key | VARCHAR(100) | 是 | 本次操作的请求标识；重复提交时保持不变。 |
| source_module | VARCHAR(8) | 是 | 来源模块：M1、M2、M3 或 D。 |
| operator_id | BIGINT | 否 | 实际操作用户 ID；用户操作时必填，自动任务可为空。 |
| business_type | VARCHAR(32) | 是 | 被操作的业务对象类型，取值说明见下文。 |
| business_id | VARCHAR(64) | 否 | 被操作记录的主键 ID；已有对象时必填，创建失败尚无对象时可为空。 |
| room_id | BIGINT | 否 | 关联空间 ID；空间相关操作必填，供权限过滤。 |
| department_id | BIGINT | 否 | 用于授权范围过滤的院系 ID；院系相关操作填写。 |
| action | VARCHAR(50) | 是 | 操作名称，如提交工单、派单、验收通过或通知重发。 |
| before_status | VARCHAR(32) | 否 | 操作前状态；新建或无状态变化时可为空。 |
| after_status | VARCHAR(32) | 否 | 操作后状态；失败、拒绝或无状态变化时可为空。 |
| detail | VARCHAR(1000) | 否 | 处理说明；取消、驳回、改派、失败等需要原因时必填。 |
| result | VARCHAR(16) | 是 | 操作结果：SUCCESS、FAILURE、DENIED。 |
| created_at | DATETIME | 是 | 操作实际发生时间，由服务端填写。 |

**结果取值：**

| 值 | 含义 | 填写要求 |
| --- | --- | --- |
| SUCCESS | 操作成功 | 记录实际完成的操作及必要的状态变化。 |
| FAILURE | 操作失败 | detail 保存失败原因，不伪造成功后的状态。 |
| DENIED | 操作被拒绝 | detail 保存权限不足、状态不符等拒绝原因。 |

**约束与索引：**

① id 为主键；(source_module, request_key) 联合唯一，防止同一模块重复提交同一次操作。同一次业务变化的通知记录与审计记录可以分别保存，通过来源模块和业务编号关联查询。

② 取消、驳回、改派、失败和拒绝操作必须填写说明；自动任务在 action 或 detail 中注明系统及任务名称，不填写虚构用户。各模块的前后状态使用其自身状态值，不要求统一成同一套业务状态。

③ 操作审计只新增和查询，不提供普通修改、删除入口。业务取消、资源停用或用户停用后仍保留历史记录；需要更正时追加说明记录。日志不保存密码、完整登录凭证、完整联系方式或附件公开链接。

④ 建议建立 (source_module, business_type, business_id, created_at)、(operator_id, created_at)、(room_id, created_at)、(department_id, created_at) 索引。查询由 D 校验角色和数据范围，不允许仅根据客户端传入的院系或空间决定权限。

## 业务对象类型与关联关系

| business_type    值 | 对象说明 | business_id    对应内容 |
| --- | --- | --- |
| RESERVATION | M1 座位预约 | m1_reservation.id   的字符串形式。 |
| APPLICATION | M2 整教室申请 | m2_classroom_application.id   的字符串形式。 |
| REPAIR_ORDER | M3 维修工单 | m3_repair_order.id   的字符串形式。 |
| ROOM 或 SEAT | 空间或座位管理 | d_room.id   或 d_seat.id 的字符串形式。 |
| USER | 用户及角色分配管理 | 被管理的 sys_user.id 的字符串形式。 |
| NOTIFICATION | 通知手动重发 | 被重发的 d_notification.id 的字符串形式。 |

一名用户可以接收多条通知，也可以产生多条操作记录；一条预约、申请或工单可以关联多条通知和审计。业务编号使用稳定的主键 ID，不因展示名称或单号改变而变化。room_id、department_id 用于授权范围过滤，由来源模块按可信业务信息填写；不适用时为空，不以 0 代替空值。

通知记录和操作审计由 D 统一维护。业务模块提供业务信息，D 校验后保存；不通过通知或审计表直接修改预约、审批及工单状态。跨模块关联不进行级联删除，历史业务关联需要保留。

## 通知提交凭据

`V2__notification_submission.sql` 增加由 `source_module` 和 `request_key` 组成主键的提交凭据。D 在写入通知记录的同一事务保存请求摘要 `request_hash`。摘要包含业务字段、通知内容和按用户 ID 排序的接收人集合，重复提交返回原批次的记录 ID；同键内容不一致时拒绝。

### V3 审批规则审计

d_audit_log.business_type 的检查约束新增 APPROVAL_RULE。仅 M2 可写，操作人必填，规则 ID 写入 business_id，教室和院系按范围可空。d_notification 保持原约束。回退时保留扩展约束和既有审计记录，旧版读取程序需兼容新枚举。
