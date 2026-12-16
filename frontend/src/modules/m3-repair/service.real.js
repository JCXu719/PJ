import * as api from '@/api/m3-repair'

const asList = (data) => (Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [])

const categoryLabels = {
  ELECTRIC: '水电设施', LIGHTING: '照明设备', NETWORK: '网络与插座',
  HVAC: '空调设备', FURNITURE: '桌椅家具', OTHER: '其他',
}
const statuses = { PENDING_DISPATCH: 'PENDING_ASSIGN', ASSIGNED: 'PENDING_REPAIR', PROCESSING: 'REPAIRING' }
const actions = {
  CREATE: '提交报修', ASSIGN: '派单', REASSIGN: '改派', START_REQUEST: '申请开始维修',
  START: '开始维修', PROGRESS: '更新进度', SUBMIT_RESULT: '提交完工', ACCEPT: '验收通过',
  REWORK: '返修', CANCEL: '撤销', ESCALATE: '超时升级', RESOURCE_SYNC: '同步维修限制',
  CHANGE_ACCEPTOR: '变更验收人',
}
const toTicket = (order) => ({
  ...order,
  faultType: categoryLabels[order.category],
  status: statuses[order.status] || order.status,
  escalateLevel: order.escalated ? 1 : 0,
  timeline: order.timeline?.map((entry) => ({ ...entry, action: actions[entry.action] || entry.action })),
})

let tickets = []

export const getTicket = async (id) => toTicket(await api.getRepairOrder(id))
export const listAcceptanceTickets = async () => asList(await api.listRepairOrders({ view: 'acceptance' })).map(toTicket)
export const uploadAttachment = async (file, stage) => (await api.uploadRepairAttachment(file, stage)).id
export const listRooms = api.listRepairRooms
export const listSeats = api.listRepairSeats
export const downloadAttachment = api.downloadRepairAttachment
export const takeOverAcceptance = (id, acceptorId, reason) => api.designateAcceptor(id, { acceptorId, reason })

export async function listWorkers() {
  return asList(await api.listRepairWorkers()).map((worker) => ({ id: worker.id, name: worker.realName }))
}

export async function listAllTickets() {
  tickets = asList(await api.listRepairOrders()).map(toTicket)
  return tickets
}

export async function listMyTickets() {
  return asList(await api.listRepairOrders({ view: 'reported' })).map(toTicket)
}

export async function listWorkerTickets() {
  return asList(await api.listRepairOrders({ view: 'assigned' })).map(toTicket)
}

export async function createTicket(payload) {
  const category = Object.keys(categoryLabels).find((code) => categoryLabels[code] === payload.faultType) || 'OTHER'
  return toTicket(await api.createRepairOrder({
    roomId: payload.roomId, seatId: payload.seatId, category, title: payload.title,
    locationDetail: payload.location, description: payload.description, contact: payload.contact,
    requestId: payload.requestId, attachmentIds: payload.attachmentIds,
  }))
}

export async function assignTicket(ticketId, workerId, note) {
  return api.assignRepairOrder(ticketId, { workerId, note })
}

export async function startRepair(ticketId, actorName) {
  return api.startRepairOrder(ticketId, { actorName })
}

export async function addProgress(ticketId, note, actorName) {
  return api.addRepairProgress(ticketId, { note, actorName })
}

export async function submitCompletion(ticketId, result, actorName, attachmentIds) {
  return api.completeRepairOrder(ticketId, { result, attachmentIds })
}

export async function acceptTicket(ticketId, passed, note, actorName) {
  return api.acceptRepairOrder(ticketId, { passed, note, actorName })
}

export async function cancelTicket(ticketId, reason, actorName) {
  return api.cancelRepairOrder(ticketId, { reason, actorName })
}

export async function evaluateTicket(ticketId, score, comment) {
  return toTicket(await api.evaluateRepairOrder(ticketId, { score, comment }))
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
