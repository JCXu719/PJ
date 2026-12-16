import { mockRoute, mockError } from './index'
import { departmentOf, openingTimes, paginate, roomSummary, rooms, seats, userByToken } from './db'
import { hasGlobalAccess, slotError } from '@/modules/d-space/model'

const beijing = value => new Date(Date.parse(value) + 8 * 3600000).toISOString().slice(0, 19) + '+08:00'
const now = () => new Date().toISOString()
const types = ['CLASSROOM', 'LIBRARY_STUDY', 'OTHER_STUDY']
const statuses = ['NORMAL', 'DISABLED', 'RETIRED']
const nextId = rows => rows.reduce((max, row) => Math.max(max, row.id), 0) + 1
const shape = (obj, fields, full = false) => {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) invalid('body', '请提交对象')
  for (const field of Object.keys(obj)) if (!fields.includes(field)) invalid(field, '未知字段')
  if (full) for (const field of fields) if (!Object.hasOwn(obj, field)) invalid(field, '缺少必填字段')
}

function invalid(field, message = '参数不合法') {
  throw mockError(400, 'VALIDATION_ERROR', '请求参数校验失败', [{ field, message }])
}

function forbidden() {
  throw mockError(403, 'AUTH_FORBIDDEN', '没有访问该资源的权限')
}

function access(ctx) {
  const user = userByToken(ctx.headers.authorization)
  if (!user) throw mockError(401, ctx.headers.authorization ? 'AUTH_TOKEN_INVALID' : 'AUTH_TOKEN_MISSING', '请重新登录')
  const mode = ctx.query.viewMode ?? 'PUBLIC'
  if (mode === 'PUBLIC') {
    if (!user.roles.some(r => r.roleCode === 'STUDENT' && r.scopeType === 'GLOBAL' && r.scopeRefId == null)) forbidden()
    return { global: false, visible: room => room.status === 'NORMAL'
      && (room.departmentId == null || room.departmentId === user.departmentId) }
  }
  if (mode !== 'ADMIN') invalid('viewMode')
  const global = hasGlobalAccess(user.roles)
  const grants = user.roles.filter(r => r.roleCode === 'CLASSROOM_ADMIN' && r.scopeType === 'ROOM' && r.scopeRefId > 0)
  if (!global && !grants.length) forbidden()
  return { global, visible: room => global || grants.some(r => r.scopeRefId === room.id) }
}

function route(method, path, handler) {
  mockRoute(method, path, ctx => {
    if (method !== 'get') ctx.query = { viewMode: 'ADMIN' }
    const scope = access(ctx)
    const { roomId, seatId } = ctx.params
    if (roomId && !/^[1-9]\d*$/.test(roomId)) invalid('roomId')
    if (seatId && !/^[1-9]\d*$/.test(seatId)) invalid('seatId')
    const seat = seatId && seats.find(s => s.id === Number(seatId))
    if (seatId && !seat) throw mockError(404, 'SEAT_NOT_FOUND', '座位不存在')
    const room = rooms.find(r => r.id === (seat ? seat.roomId : Number(roomId)))
    if ((roomId || seatId) && !room) throw mockError(404, 'ROOM_NOT_FOUND', '空间不存在')
    if (room && !scope.visible(room)) forbidden()
    // 返回独立快照，表单编辑及后续 Mock 写入均不能就地改变上次响应。
    return JSON.parse(JSON.stringify(handler({ ...ctx, ...scope, room, seat }), (field, value) =>
      ['createdAt', 'updatedAt'].includes(field) ? beijing(value) : value))
  })
}

function pageOf(items, query) {
  const page = Number(query.page ?? 1)
  const size = Number(query.size ?? 20)
  if (!Number.isInteger(page) || page < 1 || page > 2147483647) invalid('page')
  if (!Number.isInteger(size) || size < 1 || size > 100) invalid('size')
  return paginate(items, { page, size })
}

function flag(query, name) {
  if (query[name] == null) return undefined
  if (!['true', 'false'].includes(String(query[name]))) invalid(name)
  return String(query[name]) === 'true'
}

function editable(resource, type) {
  if (resource.status === 'RETIRED') throw mockError(409, type + '_RETIRED', '已注销资源不可修改')
}

route('get', '/rooms', ({ query, visible }) => {
  const { campus, building, floor, roomType, departmentId, status, keyword } = query
  if (status != null && !statuses.includes(status)) invalid('status')
  if (roomType != null && !types.includes(roomType)) invalid('roomType')
  if (query.viewMode !== 'ADMIN' && status && status !== 'NORMAL') forbidden()
  if (keyword?.length > 100) invalid('keyword')
  if (campus?.length > 50) invalid('campus')
  if (building?.length > 50) invalid('building')
  if (floor != null && !Number.isInteger(Number(floor))) invalid('floor')
  if (departmentId != null && !Number.isInteger(Number(departmentId))) invalid('departmentId')
  return pageOf(rooms.filter(r => visible(r)
    && (campus == null || r.campus === campus)
    && (building == null || r.building === building)
    && (floor == null || r.floor === Number(floor))
    && (!roomType || r.roomType === roomType)
    && (departmentId == null || r.departmentId === Number(departmentId))
    && (!status || r.status === status)
    && (!keyword || [r.roomName, r.roomCode].some(text => text.includes(keyword)))), query)
})

function slotsFor(room) {
  return openingTimes.filter(s => s.roomId === room.id)
    .sort((a, b) => a.weekday - b.weekday || a.openTime.localeCompare(b.openTime) || a.id - b.id)
}

route('get', '/rooms/{roomId}', ({ room }) => ({
  ...room, seatSummary: roomSummary(room), openingTimes: slotsFor(room),
}))

function saveRoom({ body, room, global }) {
  const fields = ['roomCode', 'roomName', 'campus', 'building', 'floor', 'roomType', 'departmentId', 'capacity']
  shape(body, fields, !!room)
  if (!room && !global) forbidden()
  if (room) editable(room, 'ROOM')
  for (const [field, limit] of Object.entries({ roomCode: 32, roomName: 100, campus: 50 })) {
    if (typeof body[field] !== 'string' || !body[field].trim() || body[field].length > limit) invalid(field)
  }
  const { building = null, floor = null, departmentId = null, roomType, capacity } = body
  if (building != null && (typeof building !== 'string' || building.length > 50)) invalid('building')
  if (floor != null && (!Number.isInteger(floor) || floor < -10 || floor > 200)) invalid('floor')
  if (!types.includes(roomType)) invalid('roomType')
  if (!Number.isInteger(capacity) || capacity < 1 || capacity > 2147483647) invalid('capacity')
  if (departmentId != null && (!Number.isInteger(departmentId) || !departmentOf(departmentId))) invalid('departmentId')
  if (!global && fields.some(f => f !== 'roomName' && body[f] !== room[f])) forbidden()
  if (rooms.some(r => r !== room && r.roomCode === body.roomCode)) {
    throw mockError(409, 'ROOM_CODE_DUPLICATE', '空间编号已存在')
  }
  const data = { ...body, building, floor, departmentId, departmentName: departmentOf(departmentId)?.departmentName ?? null, updatedAt: now() }
  if (room) return Object.assign(room, data)
  const created = { ...data, id: nextId(rooms), status: 'NORMAL', statusReason: null, createdAt: now() }
  rooms.push(created)
  return { status: 201, data: created }
}

route('post', '/rooms', saveRoom)
route('put', '/rooms/{roomId}', saveRoom)

function updateStatus({ room, seat, body, global }) {
  shape(body, ['status', 'reason'])
  const { status, reason } = body
  if (!statuses.includes(status)) invalid('status')
  if (reason != null && (typeof reason !== 'string' || [...reason].length > 255)) invalid('reason')
  if (status !== 'NORMAL' && !reason?.trim()) invalid('reason', '请填写停用或注销原因')
  if (status === 'RETIRED' && !global) forbidden()
  const item = seat || room
  if (item.status === status) return item
  editable(item, seat ? 'SEAT' : 'ROOM')
  return Object.assign(item, { status, statusReason: status === 'NORMAL' ? null : reason, updatedAt: now() })
}

route('patch', '/rooms/{roomId}/status', updateStatus)
route('patch', '/seats/{seatId}/status', updateStatus)

route('get', '/rooms/{roomId}/seats', ({ query, room }) => {
  const fixed = flag(query, 'hasFixedSocket')
  const track = flag(query, 'hasTrackSocket')
  if (query.status != null && !statuses.includes(query.status)) invalid('status')
  if (query.seatNo && [...query.seatNo].length > 32) invalid('seatNo')
  return pageOf(seats.filter(s => s.roomId === room.id
    && (fixed == null || fixed === s.hasFixedSocket)
    && (track == null || track === s.hasTrackSocket)
    && (!query.status || s.status === query.status)
    && (query.seatNo == null || s.seatNo === query.seatNo))
    .sort((a, b) => a.seatNo === b.seatNo ? a.id - b.id : a.seatNo < b.seatNo ? -1 : 1), query)
})

route('get', '/seats/{seatId}', ({ room, seat }) => ({
  ...seat, roomCode: room.roomCode, roomName: room.roomName, roomStatus: room.status, departmentId: room.departmentId,
}))

function seatFields(item, full = false) {
  shape(item, ['seatNo', 'hasFixedSocket', 'hasTrackSocket'], full)
  const { seatNo, hasFixedSocket = false, hasTrackSocket = false } = item
  if (typeof seatNo !== 'string' || !seatNo.trim() || [...seatNo].length > 32) invalid('seatNo')
  if (typeof hasFixedSocket !== 'boolean') invalid('hasFixedSocket')
  if (typeof hasTrackSocket !== 'boolean') invalid('hasTrackSocket')
  return { seatNo, hasFixedSocket, hasTrackSocket }
}

function uniqueSeats(room, items, exclude) {
  // V1 使用 utf8mb4_0900_bin，编号区分大小写，不做归一化。
  const used = new Set(seats.filter(s => s.roomId === room.id && s !== exclude).map(s => s.seatNo))
  for (const { seatNo } of items) {
    if (used.has(seatNo)) throw mockError(409, 'SEAT_NO_DUPLICATE', '空间内座位编号已存在')
    used.add(seatNo)
  }
}

function register(room, list) {
  if (!Array.isArray(list) || !list.length || list.length > 200) invalid('seats', '登记数量须为 1～200')
  const items = list.map(item => seatFields(item))
  editable(room, 'ROOM')
  uniqueSeats(room, items)
  let id = nextId(seats)
  const created = items.map(item => ({
    ...item, id: id++, roomId: room.id, status: 'NORMAL', statusReason: null, createdAt: now(), updatedAt: now(),
  }))
  seats.push(...created)
  return created
}

route('post', '/rooms/{roomId}/seats', ({ body, room }) => ({ status: 201, data: register(room, [body])[0] }))
route('post', '/rooms/{roomId}/seats/batch', ({ body, room }) => {
  shape(body, ['seats'], true)
  return { status: 201, data: { items: register(room, body.seats) } }
})
route('put', '/seats/{seatId}', ({ body, seat, room }) => {
  const item = seatFields(body, true)
  editable(seat, 'SEAT')
  uniqueSeats(room, [item], seat)
  return Object.assign(seat, item, { updatedAt: now() })
})

route('get', '/rooms/{roomId}/opening-times', ({ room, query }) => {
  const enabled = flag(query, 'isEnabled')
  const day = Number(query.weekday)
  if (query.weekday != null && (!Number.isInteger(day) || day < 1 || day > 7)) invalid('weekday')
  return { items: slotsFor(room).filter(s => (query.weekday == null || s.weekday === day)
    && (enabled == null || enabled === s.isEnabled)) }
})

route('put', '/rooms/{roomId}/opening-times', ({ body, room }) => {
  editable(room, 'ROOM')
  shape(body, ['slots'], true)
  if (!Array.isArray(body.slots)) invalid('slots')
  const slots = body.slots.map(item => {
    shape(item, ['weekday', 'openTime', 'closeTime', 'isEnabled'])
    return { isEnabled: true, ...item }
  })
  const error = slotError(slots)
  if (error) {
    const { status, code, message, field } = error
    throw mockError(status, code, message, field ? [{ field, message }] : undefined)
  }
  let id = nextId(openingTimes)
  for (let i = openingTimes.length - 1; i >= 0; i--) {
    if (openingTimes[i].roomId === room.id) openingTimes.splice(i, 1)
  }
  for (const slot of slots) openingTimes.push({ ...slot, id: id++, roomId: room.id, createdAt: now(), updatedAt: now() })
  return { items: slotsFor(room) }
})
