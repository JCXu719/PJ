import http from './http'

export const getRepairOrder = (id) => http.get('/repair-orders/' + id)
export const listRepairRooms = () => http.get('/repair-rooms')
export const listRepairSeats = (roomId) => http.get('/repair-rooms/' + roomId + '/seats')
export const designateAcceptor = (id, payload) => http.post('/repair-orders/' + id + '/acceptor', payload)

export function uploadRepairAttachment(file, stage) {
  const payload = new FormData()
  payload.append('file', file)
  payload.append('stage', stage)
  return http.post('/repair-attachments', payload)
}

export async function downloadRepairAttachment(orderId, attachment) {
  const data = await http.get('/repair-orders/' + orderId + '/attachments/' + attachment.id, { responseType: 'blob' })
  const url = URL.createObjectURL(data)
  const a = document.createElement('a')
  a.href = url
  const extension = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp' }[attachment.mimeType]
  a.download = 'repair-' + attachment.id + '.' + extension
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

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
