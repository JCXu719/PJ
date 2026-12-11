import { ref } from 'vue'
import * as api from '@/api/m2-classroom'

const asList = (data) => (Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [])

let applications = []
const flow = ref(null)
let flowDepartment = ''

export async function refreshFlowPreview(departmentName) {
  const data = await api.previewApprovalFlow({ departmentName })
  flow.value = data
  flowDepartment = departmentName
  return data
}

export function flowPreview(departmentName) {
  const current = flow.value
  if (current && flowDepartment === departmentName) return current
  return { ruleName: '', deadlineHours: 24, steps: [] }
}

export async function listMyApplications(applicantId) {
  return asList(await api.listClassroomApplications({ applicantId }))
}

export async function listAllApplications() {
  applications = asList(await api.listClassroomApplications())
  return applications
}

export async function listPendingForRole(roleCode) {
  return asList(await api.listClassroomApplications({ status: 'PENDING_APPROVAL', roleCode }))
}

export async function approveApplication(applicationId, comment, actorName) {
  return api.approveClassroomApplication(applicationId, { comment, actorName })
}

export async function rejectApplication(applicationId, reason, actorName) {
  return api.rejectClassroomApplication(applicationId, { reason, actorName })
}

export async function cancelApplication(applicationId, reason) {
  return api.cancelClassroomApplication(applicationId, { reason })
}

export async function createApplication(payload) {
  return api.createClassroomApplication(payload)
}

export async function listRules() {
  return asList(await api.listApprovalRules())
}

export async function saveRule(rule) {
  if (rule.id) await api.updateApprovalRule(rule.id, rule)
  else await api.createApprovalRule(rule)
  return listRules()
}

export async function toggleRule(ruleId, enabled) {
  await api.toggleApprovalRule(ruleId, enabled)
  return listRules()
}

export function statsOverview() {
  return {
    pending: applications.filter((item) => item.status === 'PENDING_APPROVAL').length,
    approved: applications.filter((item) => item.status === 'APPROVED').length,
    rejected: applications.filter((item) => item.status === 'REJECTED').length,
    expired: applications.filter((item) => item.status === 'EXPIRED').length,
  }
}
