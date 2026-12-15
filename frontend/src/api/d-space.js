import http from './http'

export function listRooms(params = {}) {
  return http.get('/rooms', { params })
}

export function getRoom(roomId, params = {}) {
  return http.get(`/rooms/${roomId}`, { params })
}

export function createRoom(payload) {
  return http.post('/rooms', payload)
}

export function updateRoom(roomId, payload) {
  return http.put(`/rooms/${roomId}`, payload)
}

export function updateRoomStatus(roomId, payload) {
  return http.patch(`/rooms/${roomId}/status`, payload)
}

export function listSeats(roomId, params = {}) {
  return http.get(`/rooms/${roomId}/seats`, { params })
}

export function getSeat(seatId, params = {}) {
  return http.get(`/seats/${seatId}`, { params })
}

export function createSeat(roomId, payload) {
  return http.post(`/rooms/${roomId}/seats`, payload)
}

export function batchCreateSeats(roomId, seats) {
  return http.post(`/rooms/${roomId}/seats/batch`, { seats })
}

export function updateSeat(seatId, payload) {
  return http.put(`/seats/${seatId}`, payload)
}

export function updateSeatStatus(seatId, payload) {
  return http.patch(`/seats/${seatId}/status`, payload)
}

export function listOpeningTimes(roomId, params = {}) {
  return http.get(`/rooms/${roomId}/opening-times`, { params })
}

export function replaceOpeningTimes(roomId, slots) {
  return http.put(`/rooms/${roomId}/opening-times`, { slots })
}
