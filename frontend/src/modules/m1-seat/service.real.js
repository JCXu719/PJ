import { campusClock } from './bookingHours'
import { ref } from 'vue'
import * as api from '@/api/m1-seat'
import { collectPages } from '@/modules/d-space/model'

const asList = (data) => (Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [])

const occupiedSeats = ref({})
const blockedRooms = ref({ range: '', ids: [] })
const rangeKey = ({ date, start, end }) => `${date}|${start}|${end}`

const checkinKey = (roomId, date) => {
  const { dates, time } = campusClock(date)
  return [roomId, dates[0], time.slice(0, 2)].join('|')
}
const checkinCodes = ref({})

export function getOccupiedSeatIds(scope) {
  const entry = occupiedSeats.value[String(scope.roomId)]
  return entry && entry.range === rangeKey(scope) ? entry.ids : []
}

export function isRoomBlocked(roomId, scope) {
  if (!scope) return false
  return blockedRooms.value.range === rangeKey(scope) && blockedRooms.value.ids.includes(Number(roomId))
}

let latestRequest = 0
export async function refreshOccupiedSeats(scope) {
  const request = ++latestRequest
  const data = await api.listOccupiedSeats({ date: scope.date, start: scope.start, end: scope.end })
  if (request !== latestRequest) return
  const range = rangeKey(scope)
  const map = {}
  for (const item of asList(data)) {
    if (item?.roomId == null || item?.seatId == null) continue
    const key = String(item.roomId)
    if (!map[key]) map[key] = { range, ids: [] }
    map[key].ids.push(item.seatId)
  }
  occupiedSeats.value = map
  blockedRooms.value = {
    range,
    ids: Array.isArray(data?.blockedRoomIds) ? data.blockedRoomIds.map(Number) : [],
  }
  return map
}

export function getCheckinCode(roomId, date = new Date()) {
  return checkinCodes.value[checkinKey(roomId, date)] || '------'
}

export async function refreshCheckinCode(roomId, date = new Date()) {
  const key = checkinKey(roomId, date)
  const data = await api.getRoomCheckinCode(roomId)
  const code = data?.code ?? data?.checkinCode
  if (!/^[0-9]{6}$/.test(code) || (data.roomId != null && Number(data.roomId) !== Number(roomId))
      || (data.validFrom && !(Date.parse(data.validFrom) <= date.getTime()))
      || (data.validUntil && !(date.getTime() < Date.parse(data.validUntil)))) {
    throw new Error('签到码或有效时段异常，请检查设备时间')
  }
  checkinCodes.value = { ...checkinCodes.value, [key]: code }
  return code
}

export async function listBookings() {
  return collectPages((page, size) => api.listReservations({ viewMode: 'SELF', page, size }))
}

export async function listAllBookings(filters = {}) {
  return collectPages((page, size) => api.listReservations({ viewMode: 'ADMIN', ...filters, page, size }))
}

export async function createBooking(payload) {
  return api.createReservation({
    roomId: payload.roomId,
    seatId: payload.seatId,
    date: payload.date,
    start: payload.start,
    end: payload.end,
    requestKey: payload.requestKey,
  })
}

export async function cancelBooking(bookingId, reason = '学生主动取消') {
  return api.cancelReservation(bookingId, { reason })
}

export async function cancelByAdmin(bookingId, reason) {
  return api.cancelReservationByAdmin(bookingId, { reason })
}

export async function checkinBooking(bookingId, code) {
  return api.checkinReservation(bookingId, { code })
}

export async function getCreditInfo(userId) {
  return api.getReservationCredit(userId)
}

export async function getStats(bookingsInRange, range) {
  if (Array.isArray(range) && range.length === 2 && range[0] && range[1]) {
    const data = await api.getReservationStats({ dateFrom: range[0], dateTo: range[1] })
    return asList(data)
  }
  const map = new Map()
  for (const booking of bookingsInRange || []) {
    const key = booking.roomId
    if (!map.has(key)) {
      map.set(key, { roomId: key, roomName: booking.roomName, total: 0, checkedIn: 0, cancelled: 0, noShow: 0 })
    }
    const row = map.get(key)
    row.total += 1
    if (booking.status === 'CHECKED_IN' || booking.status === 'COMPLETED') row.checkedIn += 1
    if (booking.status === 'CANCELLED') row.cancelled += 1
    if (booking.status === 'NO_SHOW') row.noShow += 1
  }
  return [...map.values()].map((row) => ({
    ...row,
    checkinRate: row.total ? Math.round((row.checkedIn / row.total) * 100) : 0,
  }))
}

export function listViolations(params) {
  return api.listViolations(params)
}

export function correctViolation(id, reason) {
  return api.correctViolation(id, { reason })
}
