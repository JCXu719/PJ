import { mockRoute, mockError } from './index'
import { auditLogs, notifications, paginate, userByToken } from './db'

const now = () => new Date().toISOString()

mockRoute('get', '/notifications', (ctx) => {
  const { receiverId, status, sourceModule, businessId, page, size } = ctx.query
  const filtered = notifications
    .filter((item) => {
      if (receiverId && item.receiverId !== Number(receiverId)) return false
      if (status && item.status !== status) return false
      if (sourceModule && item.sourceModule !== sourceModule) return false
      if (businessId && !String(item.businessId).includes(String(businessId))) return false
      return true
    })
    .sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt))
  return paginate(filtered, { page, size })
})

mockRoute('post', '/notifications/{notificationId}/retry', (ctx) => {
  if (!ctx.headers.idempotencyKey) {
    throw mockError(400, 'IDEMPOTENCY_KEY_REQUIRED', '手动重发必须携带 Idempotency-Key')
  }
  const notification = notifications.find((item) => String(item.id) === ctx.params.notificationId)
  if (!notification) throw mockError(404, 'NOTIFICATION_NOT_FOUND', '通知记录不存在')
  if (notification.status !== 'FAILED') {
    throw mockError(409, 'RETRY_CONFLICT', '仅失败状态的通知允许重发')
  }
  const operator = userByToken(ctx.headers.authorization)
  notification.retryCount += 1
  notification.lastRetryAt = now()
  notification.lastRetryBy = operator ? operator.id : null
  notification.status = 'SENT'
  notification.sentAt = now()
  notification.errorMessage = undefined
  notification.updatedAt = now()
  return { status: 202, data: { notificationId: notification.id, retryCount: notification.retryCount } }
})

mockRoute('get', '/audit-logs', (ctx) => {
  const { sourceModule, result, operatorId, businessId, page, size } = ctx.query
  const filtered = auditLogs
    .filter((item) => {
      if (sourceModule && item.sourceModule !== sourceModule) return false
      if (result && item.result !== result) return false
      if (operatorId && item.operatorId !== Number(operatorId)) return false
      if (businessId && !String(item.businessId).includes(String(businessId))) return false
      return true
    })
    .sort((a, b) => new Date(b.occurredAt) - new Date(a.occurredAt))
  return paginate(filtered, { page, size })
})
