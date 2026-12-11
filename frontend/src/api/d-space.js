import http from './http'

export function listRooms(params = {}) {
  return http.get('/rooms', { params })
}

export function getRoom(roomId) {
  return http.get(`/rooms/${roomId}`)
}

export function createRoom(payload) {
  return http.post('/rooms', payload)
}

export function updateRoom(roomId, payload) {
  return http.put(`/rooms/${roomId}`, payload)
}

export function updateRoomStatus(roomId, payload) {
  return http.put(`/rooms/${roomId}/status`, payload)
}

export function listSeats(roomId) {
  return http.get(`/rooms/${roomId}/seats`)
}

export function batchCreateSeats(roomId, seats) {
  return http.post(`/rooms/${roomId}/seats/batch`, { seats })
}

export function updateSeat(seatId, payload) {
  return http.put(`/seats/${seatId}`, payload)
}

export function updateSeatStatus(seatId, payload) {
  return http.put(`/seats/${seatId}/status`, payload)
}

export function listOpeningTimes(roomId) {
  return http.get(`/rooms/${roomId}/opening-times`)
}

export function replaceOpeningTimes(roomId, slots) {
  return http.put(`/rooms/${roomId}/opening-times`, { slots })
}
