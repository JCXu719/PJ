import * as api from '@/api/m2-classroom'

function dashboardRow(row) {
  return { ...row, roomName: '教室 ' + row.roomId, date: row.startAt.slice(0, 10),
    start: row.startAt.slice(11, 16), end: row.endAt.slice(11, 16) }
}

export async function listMyApplications() {
  const rows = []
  for (let page = 1; ; page++) {
    const data = await api.listClassroomApplications({ view: 'mine', page, size: 100 })
    rows.push(...data.items.map(dashboardRow))
    if (!data.items.length || rows.length >= data.total) return rows
  }
}

let pending = 0
export async function listAllApplications() {
  pending = 0
  const data = await api.listClassroomApplications({ view: 'approval', status: 'PENDING_APPROVAL', size: 4 })
  pending = data.total
  return data.items.map(dashboardRow)
}

export function statsOverview() {
  return { pending }
}

export const listRules = api.listApprovalRules
export const toggleRule = api.toggleApprovalRule

export function saveRule({ id, ...payload }) {
  return id ? api.updateApprovalRule(id, payload) : api.createApprovalRule(payload)
}
