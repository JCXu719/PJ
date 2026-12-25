import http from './http'

export function getClassroomApplication(id) {
  return http.get(`/classroom-applications/${id}`)
}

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
