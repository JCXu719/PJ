import * as api from '@/api/m3-repair'

const asList = (data) => (Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [])

let tickets = []

export async function listWorkers() {
  return asList(await api.listRepairWorkers())
}

export async function listAllTickets() {
  tickets = asList(await api.listRepairOrders())
  return tickets
}

export async function listMyTickets(reporterId) {
  return asList(await api.listRepairOrders({ reporterId }))
}

export async function listWorkerTickets(workerName) {
  return asList(await api.listRepairOrders({ workerName }))
}

export async function createTicket(payload) {
  return api.createRepairOrder(payload)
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

export async function submitCompletion(ticketId, result, actorName) {
  return api.completeRepairOrder(ticketId, { result, actorName })
}

export async function acceptTicket(ticketId, passed, note, actorName) {
  return api.acceptRepairOrder(ticketId, { passed, note, actorName })
}

export async function cancelTicket(ticketId, reason, actorName) {
  return api.cancelRepairOrder(ticketId, { reason, actorName })
}

export async function evaluateTicket(ticketId, score, comment) {
  return api.evaluateRepairOrder(ticketId, { score, comment })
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
