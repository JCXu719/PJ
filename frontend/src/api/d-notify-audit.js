import http from './http'

export function listNotifications(params = {}) {
  return http.get('/notifications', { params })
}

export function retryNotification(notificationId) {
  const idempotencyKey = `retry-${notificationId}-${Date.now()}`
  return http.post(`/notifications/${notificationId}/retry`, null, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}

export function listAuditLogs(params = {}) {
  return http.get('/audit-logs', { params })
}
