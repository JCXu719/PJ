import http from './http'

// 占位接口：M2 契约尚未建立，以下路径为前后端联调的临时约定，
// 契约确认后需在 docs/api/ 补充文档并同步调整。

export function listClassroomApplications(params = {}) {
  return http.get('/classroom-applications', { params })
}

export function createClassroomApplication(payload) {
  return http.post('/classroom-applications', payload)
}

export function approveClassroomApplication(applicationId, payload) {
  return http.post(`/classroom-applications/${applicationId}/approve`, payload)
}

export function rejectClassroomApplication(applicationId, payload) {
  return http.post(`/classroom-applications/${applicationId}/reject`, payload)
}

export function cancelClassroomApplication(applicationId, payload) {
  return http.post(`/classroom-applications/${applicationId}/cancel`, payload)
}

export function listApprovalRules() {
  return http.get('/approval-rules')
}

export function createApprovalRule(payload) {
  return http.post('/approval-rules', payload)
}

export function updateApprovalRule(ruleId, payload) {
  return http.put(`/approval-rules/${ruleId}`, payload)
}

export function toggleApprovalRule(ruleId, enabled) {
  return http.put(`/approval-rules/${ruleId}/status`, { enabled })
}

export function previewApprovalFlow(params = {}) {
  return http.get('/approval-rules/preview', { params })
}
