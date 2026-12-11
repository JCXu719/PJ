import http from './http'

// 占位接口：M3 契约尚未建立，以下路径为前后端联调的临时约定，
// 契约确认后需在 docs/api/ 补充文档并同步调整。

export function listRepairOrders(params = {}) {
  return http.get('/repair-orders', { params })
}

export function createRepairOrder(payload) {
  return http.post('/repair-orders', payload)
}

export function assignRepairOrder(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/assign`, payload)
}

export function startRepairOrder(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/start`, payload)
}

export function addRepairProgress(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/progress`, payload)
}

export function completeRepairOrder(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/complete`, payload)
}

export function acceptRepairOrder(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/acceptance`, payload)
}

export function cancelRepairOrder(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/cancel`, payload)
}

export function evaluateRepairOrder(orderId, payload) {
  return http.post(`/repair-orders/${orderId}/evaluation`, payload)
}

export function listRepairWorkers() {
  return http.get('/repair-workers')
}
