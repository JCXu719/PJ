import { campusClock } from './bookingHours'
import { todayAt } from '@/utils/date'

// 演示数据层：M1 接口契约尚未建立，这里用本地内存数据模拟服务端行为。
// 契约确认后，仅需将本文件中的函数替换为 api/m1-seat.js 的真实请求，页面无需改动。

const delay = (ms = 160) => new Promise((resolve) => setTimeout(resolve, ms))
const clone = (value) => JSON.parse(JSON.stringify(value))
const toDate = (date, time) => new Date(`${date}T${time}:00`)

let seq = 20
let nextCode = () => `RES-${todayAt(0).replaceAll('-', '')}-${String(seq++).padStart(3, '0')}`

const bookings = [
  {
    id: 1,
    code: 'RES-20261211-001',
    userId: 101,
    userName: '林知夏',
    roomId: 103,
    roomName: '图书馆三层自习室',
    building: '图书馆',
    seatId: 1093,
    seatNo: '021',
    date: todayAt(0),
    start: '09:00',
    end: '12:00',
    status: 'CHECKED_IN',
    createdAt: new Date(Date.now() - 5 * 3600000).toISOString(),
    checkinAt: new Date(Date.now() - 4.6 * 3600000).toISOString(),
  },
  {
    id: 2,
    code: 'RES-20261211-002',
    userId: 101,
    userName: '林知夏',
    roomId: 101,
    roomName: '第一教学楼 A101',
    building: '第一教学楼',
    seatId: 1004,
    seatNo: '004',
    date: todayAt(0),
    start: '15:00',
    end: '18:00',
    status: 'PENDING_CHECKIN',
    createdAt: new Date(Date.now() - 2 * 3600000).toISOString(),
  },
  {
    id: 3,
    code: 'RES-20261210-004',
    userId: 101,
    userName: '林知夏',
    roomId: 104,
    roomName: '图书馆四层静音自习室',
    building: '图书馆',
    seatId: 1121,
    seatNo: '013',
    date: todayAt(-1),
    start: '14:00',
    end: '17:00',
    status: 'COMPLETED',
    createdAt: new Date(Date.now() - 26 * 3600000).toISOString(),
    checkinAt: new Date(Date.now() - 25.5 * 3600000).toISOString(),
  },
  {
    id: 4,
    code: 'RES-20261209-003',
    userId: 101,
    userName: '林知夏',
    roomId: 108,
    roomName: '图书馆二层共享自习室',
    building: '图书馆',
    seatId: 1205,
    seatNo: '028',
    date: todayAt(-2),
    start: '10:00',
    end: '12:00',
    status: 'CANCELLED',
    cancelReason: '课程临时调整，主动取消',
    cancelledAt: new Date(Date.now() - 50 * 3600000).toISOString(),
    createdAt: new Date(Date.now() - 52 * 3600000).toISOString(),
  },
  {
    id: 5,
    code: 'RES-20261209-007',
    userId: 201,
    userName: '王雨桐',
    roomId: 102,
    roomName: '第一教学楼 A203',
    building: '第一教学楼',
    seatId: 1040,
    seatNo: '004',
    date: todayAt(-1),
    start: '08:00',
    end: '10:00',
    status: 'NO_SHOW',
    createdAt: new Date(Date.now() - 30 * 3600000).toISOString(),
  },
  {
    id: 6,
    code: 'RES-20261211-006',
    userId: 201,
    userName: '王雨桐',
    roomId: 102,
    roomName: '第一教学楼 A203',
    building: '第一教学楼',
    seatId: 1050,
    seatNo: '014',
    date: todayAt(0),
    start: '16:00',
    end: '18:00',
    status: 'PENDING_CHECKIN',
    createdAt: new Date(Date.now() - 3600000).toISOString(),
  },
  {
    id: 7,
    code: 'RES-20261211-007',
    userId: 101,
    userName: '林知夏',
    roomId: 103,
    roomName: '图书馆三层自习室',
    building: '图书馆',
    seatId: 1100,
    seatNo: '028',
    date: todayAt(1),
    start: '09:00',
    end: '11:00',
    status: 'PENDING_CHECKIN',
    createdAt: new Date(Date.now() - 1800000).toISOString(),
  },
]

const overlaps = (aStart, aEnd, bStart, bEnd) => aStart < bEnd && aEnd > bStart

export async function refreshOccupiedSeats() {}

export async function refreshCheckinCode() {}

export function getOccupiedSeatIds({ roomId, date, start, end }) {
  const from = toDate(date, start)
  const to = toDate(date, end)
  return bookings
    .filter((item) => item.roomId === Number(roomId) && item.date === date)
    .filter((item) => ['PENDING_CHECKIN', 'CHECKED_IN'].includes(item.status))
    .filter((item) => overlaps(from, to, toDate(item.date, item.start), toDate(item.date, item.end)))
    .map((item) => item.seatId)
}

export function getCheckinCode(roomId, date = new Date()) {
  const base = Number(roomId) * 7 + date.getDate() * 13 + date.getHours() * 31
  return String((base * 7919) % 1000000).padStart(6, '0')
}

export async function listBookings(userId = 101) {
  await delay()
  return clone(bookings.filter((item) => item.userId === userId).sort((a, b) => toDate(b.date, b.start) - toDate(a.date, a.start)))
}

export async function listAllBookings(filters = {}) {
  await delay()
  const { roomId, status, date } = filters
  return clone(
    bookings
      .filter((item) => (!roomId || item.roomId === Number(roomId)) && (!status || item.status === status) && (!date || item.date === date))
      .sort((a, b) => toDate(b.date, b.start) - toDate(a.date, a.start)),
  )
}

export async function createBooking(payload) {
  await delay()
  const { userId, userName, roomId, roomName, building, seatId, seatNo, date, start, end } = payload
  if (toDate(date, end) <= toDate(date, start)) {
    throw new Error('结束时间必须晚于开始时间')
  }
  const dayLimit = [todayAt(0), todayAt(1), todayAt(2)]
  if (!dayLimit.includes(date)) {
    throw new Error('仅允许预约今天、明天和后天的时段')
  }
  const occupied = getOccupiedSeatIds({ roomId, date, start, end })
  if (occupied.includes(seatId)) {
    throw new Error('该座位在所选时段已被占用，请重新选择')
  }
  const from = toDate(date, start)
  const to = toDate(date, end)
  const conflict = bookings
    .filter((item) => item.userId === userId && item.date === date)
    .filter((item) => ['PENDING_CHECKIN', 'CHECKED_IN'].includes(item.status))
    .some((item) => overlaps(from, to, toDate(item.date, item.start), toDate(item.date, item.end)))
  if (conflict) {
    throw new Error('你在该时段已有其他有效预约，不能重复预约')
  }
  const booking = {
    id: Date.now(),
    code: nextCode(),
    userId,
    userName,
    roomId,
    roomName,
    building,
    seatId,
    seatNo,
    date,
    start,
    end,
    status: 'PENDING_CHECKIN',
    createdAt: new Date().toISOString(),
  }
  bookings.push(booking)
  return clone(booking)
}

export async function cancelBooking(bookingId, reason = '学生主动取消') {
  await delay()
  const booking = bookings.find((item) => item.id === bookingId)
  if (!booking) throw new Error('预约不存在')
  if (booking.status !== 'PENDING_CHECKIN') throw new Error('仅待签到的预约允许取消')
  booking.status = 'CANCELLED'
  booking.cancelReason = reason
  booking.cancelledAt = new Date().toISOString()
  return clone(booking)
}

export async function cancelByAdmin(bookingId, reason) {
  await delay()
  const booking = bookings.find((item) => item.id === bookingId)
  if (!booking) throw new Error('预约不存在')
  if (!['PENDING_CHECKIN', 'CHECKED_IN'].includes(booking.status)) throw new Error('该预约当前状态不可取消')
  booking.status = 'CANCELLED'
  booking.cancelReason = `管理员取消：${reason}`
  booking.cancelledAt = new Date().toISOString()
  return clone(booking)
}

export async function checkinBooking(bookingId, code) {
  await delay()
  const booking = bookings.find((item) => item.id === bookingId)
  if (!booking) throw new Error('预约不存在')
  if (booking.status !== 'PENDING_CHECKIN') throw new Error('该预约不是待签到状态')
  if (!/^\d{6}$/.test(code)) throw new Error('签到码必须为 6 位数字')
  if (code !== getCheckinCode(booking.roomId)) {
    throw new Error('签到码与当前教室、时段不匹配，请查看教室屏幕后再试')
  }
  booking.status = 'CHECKED_IN'
  booking.checkinAt = new Date().toISOString()
  return clone(booking)
}

export async function getCreditInfo(userId = 101) {
  await delay(80)
  const now = Date.now()
  const weeklyCancels = bookings.filter(
    (item) => item.userId === userId && item.cancelledAt && now - new Date(item.cancelledAt).getTime() < 7 * 86400000,
  ).length
  const month = campusClock().dates[0].slice(0, 7)
  const monthlyNoShows = violations.filter(v => v.studentId === userId && v.status === 'VALID'
    && campusClock(new Date(v.occurredAt)).dates[0].startsWith(month)).length
  return {
    score: Math.max(60, 100 - weeklyCancels * 5 - monthlyNoShows * 10),
    weeklyCancels,
    monthlyNoShows,
    suspendedUntil: null,
  }
}

export async function getStats(bookingsInRange) {
  await delay(120)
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

const violations = bookings.filter(b => b.status === 'NO_SHOW').map(b => ({
  id: b.id, reservationId: b.id, studentId: b.userId, studentName: b.userName,
  occurredAt: new Date(toDate(b.date, b.start).getTime() + 900000).toISOString(),
  violationType: 'NO_SHOW', status: 'VALID',
}))

export async function listViolations({ viewMode, status, studentId, page, size }, actor) {
  const id = viewMode === 'SELF' ? actor.id : studentId
  const matches = violations.filter(v => (!id || v.studentId === id) && (!status || v.status === status))
  return { items: clone(matches.slice((page - 1) * size, page * size)), total: matches.length, page, size }
}

export async function correctViolation(id, reason, actor) {
  const row = violations.find(v => v.id === id)
  if (actor.roles[0]?.roleCode !== 'SUPER_ADMIN' || row?.status !== 'VALID') throw new Error('无法更正该记录')
  Object.assign(row, { status: 'REVOKED', correctionReason: reason, correctedAt: new Date().toISOString(), correctedBy: actor.id })
  return clone(row)
}
