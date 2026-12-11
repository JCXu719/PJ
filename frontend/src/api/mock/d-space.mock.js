import { mockRoute, mockError } from './index'
import { openingTimes, paginate, roomSummary, rooms, seats } from './db'

const now = () => new Date().toISOString()

mockRoute('get', '/rooms', (ctx) => {
  const { campus, building, floor, roomType, departmentId, status, keyword, page, size } = ctx.query
  const filtered = rooms.filter((room) => {
    if (campus && room.campus !== campus) return false
    if (building && room.building !== building) return false
    if (floor && Number(room.floor) !== Number(floor)) return false
    if (roomType && room.roomType !== roomType) return false
    if (departmentId && room.departmentId !== Number(departmentId)) return false
    if (status && room.status !== status) return false
    if (keyword) {
      const text = `${room.roomCode} ${room.roomName}`.toLowerCase()
      if (!text.includes(String(keyword).toLowerCase())) return false
    }
    return true
  })
  return paginate(filtered, { page, size })
})

mockRoute('post', '/rooms', (ctx) => {
  const { roomCode, roomName, campus, roomType, capacity } = ctx.body
  if (!roomCode || !roomName || !campus || !roomType) {
    throw mockError(400, 'INVALID_ARGUMENT', '空间编号、名称、校区和类型不能为空')
  }
  if (!capacity || Number(capacity) <= 0) {
    throw mockError(400, 'CAPACITY_INVALID', '容量必须大于 0')
  }
  if (rooms.some((room) => room.roomCode === roomCode)) {
    throw mockError(409, 'ROOM_CODE_EXISTS', '空间编号已存在')
  }
  const room = {
    id: Math.max(...rooms.map((item) => item.id)) + 1,
    roomCode,
    roomName,
    campus,
    building: ctx.body.building || null,
    floor: ctx.body.floor ?? null,
    roomType,
    departmentId: ctx.body.departmentId || null,
    departmentName: null,
    capacity: Number(capacity),
    status: 'NORMAL',
    statusReason: null,
    createdAt: now(),
    updatedAt: now(),
  }
  rooms.push(room)
  return { status: 201, data: room }
})

mockRoute('get', '/rooms/{roomId}', (ctx) => {
  const room = rooms.find((item) => String(item.id) === ctx.params.roomId)
  if (!room) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  return {
    ...room,
    seatSummary: roomSummary(room),
    openingTimes: openingTimes
      .filter((slot) => slot.roomId === room.id && slot.isEnabled)
      .sort((a, b) => a.weekday - b.weekday || a.openTime.localeCompare(b.openTime)),
  }
})

mockRoute('put', '/rooms/{roomId}', (ctx) => {
  const room = rooms.find((item) => String(item.id) === ctx.params.roomId)
  if (!room) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  const body = ctx.body
  if (body.roomCode && rooms.some((item) => item.roomCode === body.roomCode && item.id !== room.id)) {
    throw mockError(409, 'ROOM_CODE_EXISTS', '空间编号已存在')
  }
  Object.assign(room, {
    roomCode: body.roomCode ?? room.roomCode,
    roomName: body.roomName ?? room.roomName,
    campus: body.campus ?? room.campus,
    building: body.building ?? room.building,
    floor: body.floor ?? room.floor,
    roomType: body.roomType ?? room.roomType,
    departmentId: body.departmentId ?? room.departmentId,
    capacity: body.capacity ? Number(body.capacity) : room.capacity,
    updatedAt: now(),
  })
  return room
})

mockRoute('put', '/rooms/{roomId}/status', (ctx) => {
  const room = rooms.find((item) => String(item.id) === ctx.params.roomId)
  if (!room) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  const { status, reason } = ctx.body
  if (!['NORMAL', 'DISABLED', 'RETIRED'].includes(status)) {
    throw mockError(400, 'INVALID_STATUS', '非法的资源状态')
  }
  if (status !== 'NORMAL' && !reason) {
    throw mockError(400, 'REASON_REQUIRED', '停用或注销时必须填写原因')
  }
  room.status = status
  room.statusReason = status === 'NORMAL' ? null : reason
  room.updatedAt = now()
  return room
})

mockRoute('get', '/rooms/{roomId}/seats', (ctx) => {
  const roomId = Number(ctx.params.roomId)
  if (!rooms.some((room) => room.id === roomId)) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  return { items: seats.filter((seat) => seat.roomId === roomId).sort((a, b) => a.seatNo.localeCompare(b.seatNo)) }
})

mockRoute('post', '/rooms/{roomId}/seats/batch', (ctx) => {
  const room = rooms.find((item) => String(item.id) === ctx.params.roomId)
  if (!room) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  if (room.status === 'RETIRED') throw mockError(409, 'ROOM_RETIRED', '已注销空间不能新增座位')
  const list = Array.isArray(ctx.body.seats) ? ctx.body.seats : []
  if (!list.length) throw mockError(400, 'SEATS_REQUIRED', '至少登记一个座位')
  const existing = new Set(seats.filter((seat) => seat.roomId === room.id).map((seat) => seat.seatNo))
  for (const item of list) {
    if (!item.seatNo) throw mockError(400, 'SEAT_NO_REQUIRED', '座位编号不能为空')
    if (existing.has(item.seatNo)) throw mockError(409, 'SEAT_NO_EXISTS', `座位编号 ${item.seatNo} 已存在`)
    existing.add(item.seatNo)
  }
  let nextId = Math.max(...seats.map((seat) => seat.id)) + 1
  const created = list.map((item) => ({
    id: nextId++,
    roomId: room.id,
    seatNo: item.seatNo,
    hasFixedSocket: Boolean(item.hasFixedSocket),
    hasTrackSocket: Boolean(item.hasTrackSocket),
    status: 'NORMAL',
    statusReason: null,
    createdAt: now(),
    updatedAt: now(),
  }))
  seats.push(...created)
  return { status: 201, data: { items: created } }
})

mockRoute('get', '/seats/{seatId}', (ctx) => {
  const seat = seats.find((item) => String(item.id) === ctx.params.seatId)
  if (!seat) throw mockError(404, 'SEAT_NOT_FOUND', '座位不存在')
  const room = rooms.find((item) => item.id === seat.roomId)
  return {
    ...seat,
    roomCode: room.roomCode,
    roomName: room.roomName,
    roomStatus: room.status,
    departmentId: room.departmentId,
  }
})

mockRoute('put', '/seats/{seatId}', (ctx) => {
  const seat = seats.find((item) => String(item.id) === ctx.params.seatId)
  if (!seat) throw mockError(404, 'SEAT_NOT_FOUND', '座位不存在')
  if (ctx.body.hasFixedSocket !== undefined) seat.hasFixedSocket = Boolean(ctx.body.hasFixedSocket)
  if (ctx.body.hasTrackSocket !== undefined) seat.hasTrackSocket = Boolean(ctx.body.hasTrackSocket)
  seat.updatedAt = now()
  return seat
})

mockRoute('put', '/seats/{seatId}/status', (ctx) => {
  const seat = seats.find((item) => String(item.id) === ctx.params.seatId)
  if (!seat) throw mockError(404, 'SEAT_NOT_FOUND', '座位不存在')
  const { status, reason } = ctx.body
  if (!['NORMAL', 'DISABLED', 'RETIRED'].includes(status)) {
    throw mockError(400, 'INVALID_STATUS', '非法的资源状态')
  }
  if (status !== 'NORMAL' && !reason) {
    throw mockError(400, 'REASON_REQUIRED', '停用或注销时必须填写原因')
  }
  seat.status = status
  seat.statusReason = status === 'NORMAL' ? null : reason
  seat.updatedAt = now()
  return seat
})

mockRoute('get', '/rooms/{roomId}/opening-times', (ctx) => {
  const roomId = Number(ctx.params.roomId)
  if (!rooms.some((room) => room.id === roomId)) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  const items = openingTimes
    .filter((slot) => slot.roomId === roomId)
    .sort((a, b) => a.weekday - b.weekday || a.openTime.localeCompare(b.openTime))
  return { items }
})

mockRoute('put', '/rooms/{roomId}/opening-times', (ctx) => {
  const room = rooms.find((item) => String(item.id) === ctx.params.roomId)
  if (!room) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
  if (room.status === 'RETIRED') throw mockError(409, 'ROOM_RETIRED', '已注销空间不能配置开放时间')
  const slots = Array.isArray(ctx.body.slots) ? ctx.body.slots : []
  for (const slot of slots) {
    if (!(Number(slot.weekday) >= 1 && Number(slot.weekday) <= 7)) {
      throw mockError(400, 'WEEKDAY_INVALID', '星期取值必须为 1~7')
    }
    if (String(slot.closeTime) <= String(slot.openTime)) {
      throw mockError(400, 'OPENING_TIME_INVALID_RANGE', '开放结束时间必须晚于开始时间且不可跨日')
    }
  }
  for (let index = openingTimes.length - 1; index >= 0; index -= 1) {
    if (openingTimes[index].roomId === room.id) openingTimes.splice(index, 1)
  }
  let nextId = Math.max(...openingTimes.map((slot) => slot.id), 500) + 1
  const created = slots.map((slot) => ({
    id: nextId++,
    roomId: room.id,
    weekday: Number(slot.weekday),
    openTime: slot.openTime,
    closeTime: slot.closeTime,
    isEnabled: slot.isEnabled !== false,
    createdAt: now(),
    updatedAt: now(),
  }))
  openingTimes.push(...created)
  return { items: created }
})
