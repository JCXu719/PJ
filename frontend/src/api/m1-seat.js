import http from './http'

// 模块 M1：自习座位预约 API（对齐 docs/api/module-M1-seat.openapi.yaml）

export function listReservations(params = {}) {
  return http.get('/reservations', { params })
}

export function createReservation(payload) {
  return http.post('/reservations', payload)
}

export function cancelReservation(reservationId, payload = {}) {
  return http.post(`/reservations/${reservationId}/cancel`, payload)
}

export function cancelReservationByAdmin(reservationId, payload) {
  return http.post(`/reservations/${reservationId}/admin-cancel`, payload)
}

export function checkinReservation(reservationId, payload) {
  return http.post(`/reservations/${reservationId}/checkin`, payload)
}

export function listOccupiedSeats(params = {}) {
  return http.get('/reservations/occupied-seats', { params })
}

export function getReservationCredit(userId) {
  return http.get('/reservations/credit', { params: userId ? { userId } : {} })
}

export function getRoomCheckinCode(roomId) {
  return http.get(`/rooms/${roomId}/checkin-code`)
}

export function getReservationStats(params = {}) {
  return http.get('/reservations/stats', { params })
}

export function listViolations(params = {}) {
  return http.get('/violations', { params })
}

export function correctViolation(violationId, payload) {
  return http.patch(`/violations/${violationId}/correct`, payload)
}
