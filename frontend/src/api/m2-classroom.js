import http from './http'

export function listAvailableClassrooms(params) {
  return http.get('/classroom-availability', { params })
}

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

export function listApprovalRules(params = {}) {
  return http.get('/approval-rules', { params })
}

export function createApprovalRule(payload) {
  return http.post('/approval-rules', payload)
}

export function updateApprovalRule(ruleId, payload) {
  return http.put(`/approval-rules/${ruleId}`, payload)
}

export function toggleApprovalRule(ruleId, enabled, version) {
  return http.put(`/approval-rules/${ruleId}/status`, { enabled, version })
}

export function previewApprovalFlow(params = {}) {
  return http.get('/approval-rules/preview', { params })
}
