import http from './http'

// 占位接口：M1 契约尚未建立，以下路径为前后端联调的临时约定，
// 契约确认后需在 docs/api/ 补充文档并同步调整。

export function listReservations(params = {}) {
  return http.get('/reservations', { params })
}

export function createReservation(payload) {
  return http.post('/reservations', payload)
}

export function cancelReservation(reservationId, payload) {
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
  return http.get('/reservations/credit', { params: { userId } })
}

export function getRoomCheckinCode(roomId, params = {}) {
  return http.get(`/rooms/${roomId}/checkin-code`, { params })
}
