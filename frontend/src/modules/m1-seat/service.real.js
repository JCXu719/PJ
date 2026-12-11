import { ref } from 'vue'
import * as api from '@/api/m1-seat'

const asList = (data) => (Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [])

// 占位接口约定返回 [{ roomId, seatId }]，用于一次性获取时段内全部占用座位。
const occupiedSeats = ref({})
const rangeKey = ({ date, start, end }) => `${date}|${start}|${end}`

const pad = (value) => String(value).padStart(2, '0')
const dayOf = (date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
const checkinKey = (roomId, date) => `${roomId}|${dayOf(date)}|${date.getHours()}`
const checkinCodes = ref({})

export function getOccupiedSeatIds(scope) {
  const entry = occupiedSeats.value[scope.roomId]
  return entry && entry.range === rangeKey(scope) ? entry.ids : []
}

export async function refreshOccupiedSeats(scope) {
  const data = await api.listOccupiedSeats({ date: scope.date, start: scope.start, end: scope.end })
  const range = rangeKey(scope)
  const map = {}
  for (const item of asList(data)) {
    if (item?.roomId == null || item?.seatId == null) continue
    const key = String(item.roomId)
    if (!map[key]) map[key] = { range, ids: [] }
    map[key].ids.push(item.seatId)
  }
  occupiedSeats.value = map
  return map
}

export function getCheckinCode(roomId, date = new Date()) {
  return checkinCodes.value[checkinKey(roomId, date)] || '------'
}

export async function refreshCheckinCode(roomId, date = new Date()) {
  const key = checkinKey(roomId, date)
  const data = await api.getRoomCheckinCode(roomId, { date: dayOf(date), hour: date.getHours() })
  const code = data?.code || data?.checkinCode || '------'
  checkinCodes.value = { ...checkinCodes.value, [key]: code }
  return code
}

export async function listBookings(userId) {
  return asList(await api.listReservations({ userId }))
}

export async function listAllBookings(filters = {}) {
  return asList(await api.listReservations(filters))
}

export async function createBooking(payload) {
  return api.createReservation(payload)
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

export function getStats(bookingsInRange) {
  const map = new Map()
  for (const booking of bookingsInRange) {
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
