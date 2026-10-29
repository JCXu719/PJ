# M3 数据表

## 数据表总览

| 表名 | 中文名 | 主要用途 |
| --- | --- | --- |
| m3_repair_order | 维修工单主表 | 保存故障、人员、状态、阶段期限及资源同步概况。 |
| m3_repair_attachment | 维修附件表 | 保存报修与完工图片的受控存储标识和元数据。 |
| m3_repair_log | 工单业务日志表 | 追加保存派单、维修、验收、返修、取消和接管过程。 |
| m3_repair_evaluation | 维修评价表 | 保存报修人对已完成工单的一次评价。 |
| m3_repair_escalation | 工单超时升级表 | 按阶段轮次和升级级别记录超时及通知对象。 |
| m3_resource_sync | 维修资源同步任务表 | 可靠请求M1建立或解除本工单限制，保存重试与结果。 |
| m3_event_outbox | M3业务事件发件箱表 | 与业务事务一并保存通知和公共审计待投递事件。 |

原 m3_resource_block 的独立资源停用事实不再保留为第二套权威状态。实际限制统一存入 M1 的 m1_seat_constraint，M3 改用 m3_resource_sync 表示要执行的动作及其确认结果。空间字段统一为 room_id，seat_id 仅定位故障，首版下架范围仍为整室。

每张表 id 为主键；业务字段按状态条件校验。“是”不表示全部由用户填写，标识、状态、版本、期限与时间由服务端生成。M3 内部外键禁止级联删除；用户与空间为跨模块逻辑引用。

## （一）维修工单主表 m3_repair_order

**主要用途：** 保存工单内容、当前阶段与人员，保留时限配置快照。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 工单主键。 |
| order_no | VARCHAR(32) | 是 | 对外展示的唯一工单号。 |
| reporter_id | BIGINT | 是 | 报修人ID，由登录身份确定。 |
| room_id | BIGINT | 是 | 统一空间ID，引用d_room.id。 |
| seat_id | BIGINT | 否 | 具体故障座位，非空时须属于room_id。 |
| title | VARCHAR(100) | 是 | 故障标题，去除空白后非空。 |
| category | VARCHAR(32) | 是 | ELECTRIC电气、LIGHTING照明、FURNITURE家具、NETWORK网络、HVAC空调通风、OTHER其他。 |
| location_detail | VARCHAR(200) | 是 | 空间内的具体位置。 |
| description | TEXT | 是 | 故障描述，非空。 |
| contact_cipher | VARCHAR(1000) | 是 | 加密联系方式，仅授权处理人员可读取。 |
| status | VARCHAR(32) | 是 | PENDING_DISPATCH、ASSIGNED、STARTING、PROCESSING、PENDING_ACCEPTANCE、COMPLETED、CANCELLED。 |
| assignee_id | BIGINT | 否 | 当前维修负责人；ASSIGNED及后续非取消阶段必填。 |
| acceptor_id | BIGINT | 是 | 当前指定验收人；默认报修人，不能是当前维修负责人。 |
| phase | VARCHAR(16) | 否 | DISPATCH、REPAIR、ACCEPTANCE；终态为空。 |
| phase_seq | INT | 是 | 阶段轮次，从1递增；返修进入新轮次。 |
| phase_started_at | DATETIME(3) | 否 | 当前阶段开始时间；终态可保留最后阶段开始时间。 |
| deadline_at | DATETIME(3) | 否 | 当前阶段截止时间；所有非终态必填，终态置空。 |
| dispatch_sla_minutes | INT | 是 | 待派单时限快照；默认1440，正整数。 |
| repair_sla_minutes | INT | 是 | 维修阶段时限快照；默认2880，正整数。 |
| acceptance_sla_minutes | INT | 是 | 验收阶段时限快照；默认1440，正整数。 |
| policy_version | VARCHAR(32) | 是 | 创建工单时使用的时限配置版本。 |
| request_id | VARCHAR(64) | 是 | 报修幂等请求标识。 |
| request_hash | CHAR(64) | 是 | 规范化报修内容摘要，同请求内容不一致时拒绝。 |
| version | INT | 是 | 工单并发版本，默认0，每次业务更新递增。 |
| resource_revision | BIGINT | 是 | 资源目标版本，默认0，仅BLOCK或RELEASE目标变化时递增。 |
| resource_status | VARCHAR(24) | 是 | NONE、BLOCK_PENDING、BLOCKED、RELEASE_PENDING、RELEASED、FAILED。 |
| started_at | DATETIME(3) | 否 | M1确认下架后首次进入PROCESSING的时间。 |
| submitted_at | DATETIME(3) | 否 | 最近一次提交完工时间；所有历史轮次见业务日志。 |
| completed_at | DATETIME(3) | 否 | 最终验收通过时间，仅COMPLETED非空。 |
| cancelled_at | DATETIME(3) | 否 | 取消时间，仅CANCELLED非空。 |
| cancelled_by | BIGINT | 否 | 取消操作者；CANCELLED时必填。 |
| cancel_reason | VARCHAR(500) | 否 | 取消原因；CANCELLED时必填。 |
| created_at | DATETIME(3) | 是 | 创建时间。 |
| updated_at | DATETIME(3) | 是 | 最后更新时间。 |

**约束与特殊值：** order_no 唯一，(reporter_id, request_id) 联合唯一。工单号、用户ID、资源ID不可由客户端冒用；room_id 创建后不直接变更，报错地点须在允许阶段取消后重报。ASSIGNED、STARTING、PROCESSING、PENDING_ACCEPTANCE、COMPLETED 均需 assignee_id；派单时若负责人等于验收人，须先由授权管理员指定另一验收人并记录原因。phase 映射为：PENDING_DISPATCH→DISPATCH，ASSIGNED/STARTING/PROCESSING→REPAIR，PENDING_ACCEPTANCE→ACCEPTANCE；终态phase和deadline_at为空。phase_seq仅切换阶段时增加，ASSIGNED到PROCESSING、改派、进度更新均不重置截止时间。索引 (reporter_id, created_at)、(assignee_id, status)、(acceptor_id, status)、(room_id, status)、(status, deadline_at)。resource_status为FAILED时从最新同步任务读取目标动作，页面必须区分下架失败与释放失败。

## （二）维修附件表 m3_repair_attachment

**主要用途：** 管理报修或维修结果图片，可先临时上传再绑定工单。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 附件主键。 |
| order_id | BIGINT | 否 | 关联工单；临时上传为空，绑定后必填。 |
| uploader_id | BIGINT | 是 | 上传用户ID。 |
| stage | VARCHAR(16) | 是 | REPORT报修图片或RESULT完工凭证。 |
| storage_key | VARCHAR(255) | 是 | 受控存储对象标识，不保存永久公开链接。 |
| mime_type | VARCHAR(64) | 是 | 经内容检查的图片类型。 |
| file_size | BIGINT | 是 | 文件字节数，必须大于0且不超过配置上限。 |
| sha256 | CHAR(64) | 是 | 文件内容摘要，用于完整性核验。 |
| status | VARCHAR(16) | 是 | TEMP临时、BOUND已绑定、REMOVED逻辑移除。 |
| expires_at | DATETIME(3) | 否 | 临时附件到期时间；TEMP时必填。 |
| created_at | DATETIME(3) | 是 | 上传时间。 |
| bound_at | DATETIME(3) | 否 | 绑定工单时间；BOUND时必填。 |

**约束与特殊值：** storage_key 唯一；索引 (order_id, stage, created_at)、(status, expires_at)。绑定时校验上传者、工单权限、阶段、文件真实类型和大小；TEMP只能绑定一次且不能跨用户挪用。已绑定附件必须有order_id，下载通过鉴权接口或短期签名地址，不允许凭存储键越权访问。删除仅标记REMOVED，保留关联历史；临时孤立文件可按expires_at回收。首版允许image/jpeg、image/png、image/webp，大小与数量上限通过受控配置明确。

## （三）工单业务日志表 m3_repair_log

**主要用途：** 记录用户可理解的完整处理时间线，补充公共审计但不替代它。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 业务日志主键。 |
| order_id | BIGINT | 是 | 所属工单ID。 |
| business_change_id | VARCHAR(64) | 是 | 本次业务变化标识，与发件箱及D审计关联。 |
| operator_type | VARCHAR(16) | 是 | USER或SYSTEM。 |
| operator_id | BIGINT | 否 | USER时必填；系统任务为空。 |
| action | VARCHAR(32) | 是 | CREATE、ASSIGN、REASSIGN、START_REQUEST、START、PROGRESS、SUBMIT_RESULT、ACCEPT、REWORK、CANCEL、ESCALATE、CHANGE_ACCEPTOR、RESOURCE_SYNC。 |
| from_status | VARCHAR(32) | 否 | 变更前工单状态；仅创建时可空。 |
| to_status | VARCHAR(32) | 是 | 变更后状态；进度、改派或同步日志可与前状态相同。 |
| from_assignee_id | BIGINT | 否 | 改派前负责人；初次派单为空。 |
| to_assignee_id | BIGINT | 否 | 派单或改派后的负责人。 |
| phase_seq | INT | 是 | 日志对应阶段轮次。 |
| business_version | INT | 是 | 本次处理后的工单版本。 |
| detail | TEXT | 否 | 处理说明、验收意见、改派取消或接管理由；相关操作时必填。 |
| request_id | VARCHAR(64) | 否 | 关联用户或系统请求标识。 |
| trace_id | VARCHAR(64) | 是 | 关联跨模块调用。 |
| created_at | DATETIME(3) | 是 | 操作发生时间。 |

**约束与特殊值：** business_change_id 唯一，一次已提交工单变更形成一条主业务日志；其通知与审计事件分别引用该标识。日志与工单变更同事务写入；不更新或删除既有日志。SUBMIT_RESULT、REWORK、CANCEL、REASSIGN、CHANGE_ACCEPTOR需填写说明；ACCEPT须记录验收结论；前后验收人及接管原因写入detail并同时进入审计白名单。索引 (order_id, created_at, id)、trace_id。不得将联系方式、令牌或附件公开链接写入detail。

## （四）维修评价表 m3_repair_evaluation

**主要用途：** 保存报修用户的一次有效评价。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 评价主键。 |
| order_id | BIGINT | 是 | 被评价工单ID。 |
| reporter_id | BIGINT | 是 | 评价人，必须等于工单报修人。 |
| score | TINYINT | 是 | 1至5的整数，分值越高表示越满意。 |
| comment | VARCHAR(500) | 否 | 评价意见，可为空。 |
| created_at | DATETIME(3) | 是 | 评价提交时间。 |

**约束与特殊值：** order_id 唯一；score限制为1至5。只有工单COMPLETED且当前用户等于reporter_id时可创建；并发重复提交由唯一键拒绝，不产生第二条评价。首版不提供反复修改评分入口；评价提交另写审计事件。索引 (reporter_id, created_at)。

## （五）工单超时升级表 m3_repair_escalation

**主要用途：** 按阶段轮次记录一次升级，避免定时扫描重复告警。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 升级记录主键。 |
| order_id | BIGINT | 是 | 关联工单ID。 |
| phase | VARCHAR(16) | 是 | DISPATCH、REPAIR或ACCEPTANCE。 |
| phase_seq | INT | 是 | 发生超时的阶段轮次。 |
| level | TINYINT | 是 | 首版固定1，表示本轮一级升级。 |
| deadline_snapshot | DATETIME(3) | 是 | 升级时的阶段截止时间快照。 |
| recipient_ids | JSON | 是 | 实际通知管理员用户ID数组；不能为空。 |
| reason | VARCHAR(500) | 是 | 阶段超时说明。 |
| business_change_id | VARCHAR(64) | 是 | 关联业务日志及通知审计事件。 |
| created_at | DATETIME(3) | 是 | 升级生成时间。 |

**约束与特殊值：** (order_id, phase_seq, level) 联合唯一。插入前锁定工单并再次确认未结束、phase_seq未变、当前时间已达到deadline_at；升级与日志及发件箱事件同事务写入。通知发出后即使工单进入下一阶段也保留升级历史；返修形成新phase_seq，可再次升级。索引 (order_id, created_at)、(phase, created_at)。升级不改写工单维修状态，不自动重置截止时间。

## （六）维修资源同步任务表 m3_resource_sync

**主要用途：** 保存M3到M1的可靠下架与解除请求及处理结果。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 资源同步任务主键。 |
| order_id | BIGINT | 是 | 来源工单ID。 |
| resource_revision | BIGINT | 是 | 本次资源目标版本，大于0。 |
| desired_state | VARCHAR(16) | 是 | BLOCK整室下架或RELEASE解除本工单限制。 |
| room_id | BIGINT | 是 | 目标空间ID；与工单一致。 |
| effective_at | DATETIME(3) | 是 | 本次目标动作发起时间，随同请求快照固定。 |
| idempotency_key | VARCHAR(100) | 是 | M3:工单ID:资源版本；同任务重试不变。 |
| request_hash | CHAR(64) | 是 | 规范化不可变请求快照的摘要。 |
| payload | JSON | 是 | 含来源、工单ID、空间、目标状态、版本、effective_at及trace_id的不可变请求快照。 |
| status | VARCHAR(16) | 是 | PENDING、RUNNING、SUCCEEDED、FAILED、OBSOLETE；默认PENDING。 |
| retry_count | INT | 是 | 已自动重试次数，默认0，非负。 |
| next_retry_at | DATETIME(3) | 否 | 待执行或安排自动重试时填写。 |
| lease_until | DATETIME(3) | 否 | RUNNING时的任务租约到期时间。 |
| last_error | VARCHAR(500) | 否 | 最近失败或过时原因；FAILED时必填。 |
| remote_reference | VARCHAR(100) | 否 | M1返回的限制或处理记录标识。 |
| remote_version | BIGINT | 否 | M1确认已处理的最高资源版本。 |
| confirmed_at | DATETIME(3) | 否 | M1确认目标状态的时间；SUCCEEDED时必填。 |
| trace_id | VARCHAR(64) | 是 | 跨模块追踪标识。 |
| version | INT | 是 | 任务并发版本，默认0。 |
| created_at | DATETIME(3) | 是 | 任务创建时间。 |
| updated_at | DATETIME(3) | 是 | 最后更新时间。 |

**约束与特殊值：** (order_id, resource_revision) 联合唯一；idempotency_key唯一。工单目标状态变更与任务创建同事务，网络调用在事务外。领取任务使用状态、version与租约条件更新；重试只复用原payload。SUCCEEDED必须有远端确认，网络超时不能记成功。已有更高资源版本时旧任务置OBSOLETE；旧响应不得覆盖新版本工单状态。索引 (status, next_retry_at)、(status, lease_until)、(order_id, resource_revision)。

## （七）M3业务事件发件箱表 m3_event_outbox

**主要用途：** 可靠投递M3通知和审计事件，业务成功时不会丢失待发送事实。

| 字段名 | 类型 | 是否必填 | 字段说明 |
| --- | --- | --- | --- |
| id | BIGINT | 是 | 事件主键。 |
| event_id | VARCHAR(64) | 是 | 全局唯一事件标识，重试保持不变。 |
| business_change_id | VARCHAR(64) | 是 | 同一次工单变化标识。 |
| order_id | BIGINT | 是 | 来源工单ID。 |
| event_type | VARCHAR(64) | 是 | 7.2.3.6定义的M3业务事件编码。 |
| target_service | VARCHAR(16) | 是 | NOTIFICATION或AUDIT。 |
| business_version | INT | 是 | 事件对应工单版本。 |
| payload | JSON | 是 | 按5.3.4契约保存不可变事件内容；不含密码、令牌或明文联系方式。 |
| status | VARCHAR(16) | 是 | PENDING、SENDING、ACCEPTED、FAILED；默认PENDING。 |
| retry_count | INT | 是 | 已投递重试次数，默认0，非负。 |
| next_retry_at | DATETIME(3) | 否 | 等待投递或安排重试时填写。 |
| lease_until | DATETIME(3) | 否 | SENDING时的领取租约到期时间。 |
| last_error | VARCHAR(500) | 否 | 投递失败的脱敏说明；FAILED时必填。 |
| receipt_id | BIGINT | 否 | D返回的接收凭据；ACCEPTED时必填。 |
| trace_id | VARCHAR(64) | 是 | 贯通工单、资源及公共服务。 |
| created_at | DATETIME(3) | 是 | 事件创建时间。 |
| updated_at | DATETIME(3) | 是 | 最后更新时间。 |

**约束与特殊值：** event_id 唯一；(business_change_id, target_service, event_type) 联合唯一。通知和审计各建事件，共用business_change_id而event_id不同。payload与业务变更同事务固化，失败重试不能修改原内容。按1、2、4、8、16分钟自动退避重投，达到5次后转人工处理；网络结果不明重投原event_id由D去重。ACCEPTED只表示D已可靠接收，不表示邮件已送达。索引 (status, next_retry_at)、(status, lease_until)、(order_id, created_at)。

## 关系约束与事务边界

| 关系或事务 | 设计约束 | 关联功能 |
| --- | --- | --- |
| 工单与附件日志 升级同步任务 事件 | 一对多；内部order_id外键禁止级联删除。 | M3-001至M3-011 |
| 工单与评价 | 一对零或一；order_id唯一。 | M3-008 |
| 工单与M1限制 | 通过source_module=M3及source_id=工单ID关联；source_version对应resource_revision。 | M3-010 |
| 状态变更事务 | 工单条件更新、业务日志、通知及审计事件原子提交；有资源动作时包含同步任务。 | M3-003至M3-011 |
| 阶段超时事务 | 复核工单阶段与期限，再创建唯一升级、日志及事件；不以通知成功为升级成功条件。 | M3-005 |
| 验收通过事务 | 写COMPLETED及completed_at，保存RELEASE任务和事件；随后异步释放资源。 | M3-007 |
| 通知与公共审计 | 通过event_id关联D接收凭据，通过business_change_id及trace_id关联同一次变化。 | M3-011、D-N、D-A |

状态更新采用“工单ID＋预期状态＋version”条件。开始维修与取消并发仅一方成功；验收同时核对指定验收人、当前负责人及待验收状态。查询列表采用分页，返回字段按角色裁剪，普通列表不展示完整联系方式。
