import http from './http'

export function listNotifications(params = {}) {
  return http.get('/notifications', { params })
}

export function listMyNotifications(params = {}) {
  if (import.meta.env.VITE_USE_MOCK !== 'false') return listNotifications(params)
  const { receiverId, ...filters } = params
  return http.get('/notifications/me', { params: filters })
}

export function retryNotification(notificationId, idempotencyKey) {
  return http.post(`/notifications/${notificationId}/retry`, null, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}

export function listAuditLogs(params = {}) {
  return http.get('/audit-logs', { params })
}
