import { todayAt } from '@/utils/date'

// 演示数据层：M3 接口契约尚未建立，页面通过本文件访问数据。

const delay = (ms = 160) => new Promise((resolve) => setTimeout(resolve, ms))
const clone = (value) => JSON.parse(JSON.stringify(value))

let seq = 10
const nextCode = () => `WO-${todayAt(0).replaceAll('-', '')}-${String(seq++).padStart(3, '0')}`
const iso = (minutes) => new Date(Date.now() + minutes * 60000).toISOString()

export const workers = [
  { id: 106, name: '孙立群' },
  { id: 204, name: '周强' },
  { id: 207, name: '高海峰' },
]

export const FAULT_TYPES = ['水电设施', '照明设备', '网络与插座', '空调设备', '环境卫生', '其他']

const tickets = [
  {
    id: 1,
    code: 'WO-20261211-003',
    reporterId: 101,
    reporterName: '林知夏',
    roomId: 103,
    roomName: '图书馆三层自习室',
    seatNo: '021',
    faultType: '网络与插座',
    location: '三层东侧靠窗座位区',
    description: '座位 021 的固定插座无法通电，手机和电脑均无法充电。',
    status: 'PENDING_REPAIR',
    workerId: 106,
    workerName: '孙立群',
    createdAt: iso(-190),
    deadline: iso(170),
    escalateLevel: 0,
    timeline: [
      { time: iso(-190), actor: '林知夏', action: '提交报修', note: '工单已生成，等待派单。' },
      { time: iso(-120), actor: '赵明远', action: '派单', note: '已派发给孙立群，要求今日内到场。' },
    ],
  },
  {
    id: 2,
    code: 'WO-20261211-005',
    reporterId: 202,
    reporterName: '李思远',
    roomId: 102,
    roomName: '第一教学楼 A203',
    seatNo: '',
    faultType: '空调设备',
    location: '教室后侧空调出风口',
    description: '空调运行时异响明显，且制冷效果很差。',
    status: 'REPAIRING',
    workerId: 106,
    workerName: '孙立群',
    createdAt: iso(-300),
    startedAt: iso(-150),
    deadline: iso(120),
    escalateLevel: 1,
    timeline: [
      { time: iso(-300), actor: '李思远', action: '提交报修', note: '工单已生成。' },
      { time: iso(-280), actor: '赵明远', action: '派单', note: '已派发给孙立群。' },
      { time: iso(-150), actor: '孙立群', action: '开始维修', note: '检查发现风机轴承磨损，已申请备件。' },
      { time: iso(-40), actor: '系统', action: '超时升级', note: '维修阶段超过时限，已升级至运营管理员。' },
    ],
  },
  {
    id: 3,
    code: 'WO-20261210-006',
    reporterId: 101,
    reporterName: '林知夏',
    roomId: 105,
    roomName: '第二教学楼 B201',
    seatNo: '',
    faultType: '照明设备',
    location: '教室前排照明灯带',
    description: '前排两根灯管持续闪烁。',
    status: 'PENDING_ACCEPTANCE',
    workerId: 204,
    workerName: '周强',
    createdAt: iso(-60 * 27),
    startedAt: iso(-60 * 25),
    completedAt: iso(-60 * 4),
    deadline: iso(120),
    escalateLevel: 0,
    timeline: [
      { time: iso(-60 * 27), actor: '林知夏', action: '提交报修', note: '工单已生成。' },
      { time: iso(-60 * 26), actor: '赵明远', action: '派单', note: '已派发给周强。' },
      { time: iso(-60 * 25), actor: '周强', action: '开始维修', note: '已下架该教室座位。' },
      { time: iso(-60 * 4), actor: '周强', action: '提交完工', note: '更换两根 LED 灯管，测试正常。' },
    ],
  },
  {
    id: 4,
    code: 'WO-20261209-002',
    reporterId: 202,
    reporterName: '李思远',
    roomId: 107,
    roomName: '第一教学楼 A102',
    seatNo: '012',
    faultType: '水电设施',
    location: '教室饮水机旁',
    description: '地面有轻微积水，疑似管道渗漏。',
    status: 'COMPLETED',
    workerId: 204,
    workerName: '周强',
    createdAt: iso(-60 * 50),
    startedAt: iso(-60 * 48),
    completedAt: iso(-60 * 44),
    acceptanceAt: iso(-60 * 42),
    deadline: iso(-60 * 46),
    escalateLevel: 0,
    evaluation: { score: 5, comment: '响应及时，处理干净。' },
    timeline: [
      { time: iso(-60 * 50), actor: '李思远', action: '提交报修', note: '工单已生成。' },
      { time: iso(-60 * 49), actor: '赵明远', action: '派单', note: '派发给周强。' },
      { time: iso(-60 * 48), actor: '周强', action: '开始维修', note: '关闭局部阀门并排查。' },
      { time: iso(-60 * 44), actor: '周强', action: '提交完工', note: '更换密封圈，积水清理完毕。' },
      { time: iso(-60 * 42), actor: '何建国', action: '验收通过', note: '现场确认无渗漏，座位恢复可用。' },
    ],
  },
  {
    id: 5,
    code: 'WO-20261211-007',
    reporterId: 101,
    reporterName: '林知夏',
    roomId: 108,
    roomName: '图书馆二层共享自习室',
    seatNo: '009',
    faultType: '其他',
    location: '座位 009',
    description: '桌板松动，使用时晃动明显。',
    status: 'PENDING_ASSIGN',
    workerId: null,
    workerName: null,
    createdAt: iso(-25),
    deadline: iso(-5),
    escalateLevel: 0,
    timeline: [{ time: iso(-25), actor: '林知夏', action: '提交报修', note: '工单已生成，等待派单。' }],
  },
  {
    id: 6,
    code: 'WO-20261211-008',
    reporterId: 202,
    reporterName: '李思远',
    roomId: 106,
    roomName: '第一教学楼 A305 研讨室',
    seatNo: '',
    faultType: '网络与插座',
    location: '讲台网络面板',
    description: '网口接触不良，投影无法联网。',
    status: 'PENDING_ASSIGN',
    workerId: null,
    workerName: null,
    createdAt: iso(-90),
    deadline: iso(90),
    escalateLevel: 0,
    timeline: [{ time: iso(-90), actor: '李思远', action: '提交报修', note: '工单已生成。' }],
  },
  {
    id: 7,
    code: 'WO-20261210-011',
    reporterId: 101,
    reporterName: '林知夏',
    roomId: 103,
    roomName: '图书馆三层自习室',
    seatNo: '030',
    faultType: '其他',
    location: '座位 030',
    description: '误报，实际设备正常。',
    status: 'CANCELLED',
    workerId: null,
    workerName: null,
    createdAt: iso(-60 * 20),
    deadline: iso(-60 * 18),
    escalateLevel: 0,
    cancelReason: '误报，不再需要处理',
    timeline: [
      { time: iso(-60 * 20), actor: '林知夏', action: '提交报修', note: '工单已生成。' },
      { time: iso(-60 * 19), actor: '林知夏', action: '取消工单', note: '误报，不再需要处理。' },
    ],
  },
]

const pushEvent = (ticket, actor, action, note) => {
  ticket.timeline.push({ time: new Date().toISOString(), actor, action, note })
}

export async function listWorkers() {
  await delay(80)
  return clone(workers)
}

export async function listAllTickets() {
  await delay()
  return clone([...tickets].sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt)))
}

export async function listMyTickets(reporterId = 101) {
  await delay()
  return clone(tickets.filter((item) => item.reporterId === reporterId).sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt)))
}

export async function listWorkerTickets(workerName) {
  await delay()
  return clone(tickets.filter((item) => item.workerName === workerName).sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt)))
}

export async function createTicket(payload) {
  await delay()
  if (!payload.roomId || !payload.faultType || !payload.location || !payload.description) {
    throw new Error('请完整填写教室、故障类型、位置和描述')
  }
  const ticket = {
    id: Date.now(),
    code: nextCode(),
    reporterId: payload.reporterId,
    reporterName: payload.reporterName,
    roomId: payload.roomId,
    roomName: payload.roomName,
    seatNo: payload.seatNo || '',
    faultType: payload.faultType,
    location: payload.location,
    description: payload.description,
    status: 'PENDING_ASSIGN',
    workerId: null,
    workerName: null,
    createdAt: new Date().toISOString(),
    deadline: iso(180),
    escalateLevel: 0,
    timeline: [{ time: new Date().toISOString(), actor: payload.reporterName, action: '提交报修', note: '工单已生成，等待派单。' }],
  }
  tickets.push(ticket)
  return clone(ticket)
}

export async function assignTicket(ticketId, workerId, note) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (!['PENDING_ASSIGN', 'PENDING_REPAIR', 'REPAIRING'].includes(ticket.status)) {
    throw new Error('当前状态不允许派单或改派')
  }
  const worker = workers.find((item) => item.id === Number(workerId))
  if (!worker) throw new Error('请选择维修人员')
  const wasAssigned = Boolean(ticket.workerName)
  ticket.workerId = worker.id
  ticket.workerName = worker.name
  ticket.status = 'PENDING_REPAIR'
  pushEvent(ticket, '运营管理员', wasAssigned ? '改派' : '派单', note || `已派发给${worker.name}`)
  return clone(ticket)
}

export async function startRepair(ticketId, actorName) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (ticket.status !== 'PENDING_REPAIR') throw new Error('仅待维修工单可开始维修')
  ticket.status = 'REPAIRING'
  ticket.startedAt = new Date().toISOString()
  pushEvent(ticket, actorName || ticket.workerName, '开始维修', '已到场处理，相关座位进入维修下架状态。')
  return clone(ticket)
}

export async function addProgress(ticketId, note, actorName) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (ticket.status !== 'REPAIRING') throw new Error('仅维修中工单可更新进度')
  if (!note) throw new Error('请填写维修进度说明')
  pushEvent(ticket, actorName || ticket.workerName, '更新进度', note)
  return clone(ticket)
}

export async function submitCompletion(ticketId, result, actorName) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (ticket.status !== 'REPAIRING') throw new Error('仅维修中工单可提交完工')
  if (!result) throw new Error('请填写维修结果说明')
  ticket.status = 'PENDING_ACCEPTANCE'
  ticket.completedAt = new Date().toISOString()
  pushEvent(ticket, actorName || ticket.workerName, '提交完工', result)
  return clone(ticket)
}

export async function acceptTicket(ticketId, passed, note, actorName) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (ticket.status !== 'PENDING_ACCEPTANCE') throw new Error('仅待验收工单可验收')
  if (passed) {
    ticket.status = 'COMPLETED'
    ticket.acceptanceAt = new Date().toISOString()
    pushEvent(ticket, actorName || '验收人', '验收通过', note || '故障已排除，维修限制解除。')
  } else {
    if (!note) throw new Error('验收不通过时必须填写返修原因')
    ticket.status = 'REPAIRING'
    pushEvent(ticket, actorName || '验收人', '验收不通过', note)
  }
  return clone(ticket)
}

export async function cancelTicket(ticketId, reason, actorName) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (!['PENDING_ASSIGN', 'PENDING_REPAIR'].includes(ticket.status)) {
    throw new Error('维修开始后不允许通过普通取消入口关闭工单')
  }
  if (!reason) throw new Error('请填写取消原因')
  ticket.status = 'CANCELLED'
  ticket.cancelReason = reason
  pushEvent(ticket, actorName || ticket.reporterName, '取消工单', reason)
  return clone(ticket)
}

export async function evaluateTicket(ticketId, score, comment) {
  await delay()
  const ticket = tickets.find((item) => item.id === ticketId)
  if (!ticket) throw new Error('工单不存在')
  if (ticket.status !== 'COMPLETED') throw new Error('仅已完成工单可评价')
  if (ticket.evaluation) throw new Error('该工单已评价，不能重复提交')
  ticket.evaluation = { score, comment }
  pushEvent(ticket, ticket.reporterName, '提交评价', `${score} 星：${comment || '无意见'}`)
  return clone(ticket)
}

export function ticketStats() {
  return {
    pendingAssign: tickets.filter((item) => item.status === 'PENDING_ASSIGN').length,
    repairing: tickets.filter((item) => item.status === 'REPAIRING' || item.status === 'PENDING_REPAIR').length,
    pendingAcceptance: tickets.filter((item) => item.status === 'PENDING_ACCEPTANCE').length,
    completed: tickets.filter((item) => item.status === 'COMPLETED').length,
    overdue: tickets.filter((item) => ['PENDING_ASSIGN', 'PENDING_REPAIR', 'REPAIRING'].includes(item.status) && new Date(item.deadline) < new Date()).length,
  }
}
