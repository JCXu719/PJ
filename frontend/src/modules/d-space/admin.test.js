import assert from 'node:assert/strict'
import { after, beforeEach, test } from 'node:test'
import { setImmediate } from 'node:timers/promises'
import { createServer } from 'vite'
import { createPinia, setActivePinia } from 'pinia'
import { createRenderer, createSSRApp, h, nextTick, ssrContextKey } from 'vue'
import { renderToString } from 'vue/server-renderer'
import ElementPlus, { ElMessage, ElMessageBox, ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { batchPayload, presetOpeningSlots, previewBatchSeats, roomPayload, slotError, sortOpeningSlots } from './model.js'

// 复用工程别名和 SFC 编译器；不监听端口，不连接真实后端。
process.env.VITE_USE_MOCK = 'true'
const server = await createServer({
  server: { middlewareMode: true, ws: false, watch: null },
  optimizeDeps: { noDiscovery: true, include: [] },
  appType: 'custom',
})
after(() => server.close())
const load = path => server.ssrLoadModule('/src/' + path)
globalThis.localStorage = new Map()
localStorage.getItem = localStorage.get
localStorage.setItem = localStorage.set
const api = await load('api/d-space.js')
const http = (await load('api/http.js')).default
await load('api/mock/d-space.mock.js')
const db = await load('api/mock/db.js')
const { useAuthStore } = await load('stores/auth.js')
const pinia = createPinia()
setActivePinia(pinia)
const auth = useAuthStore()
const mockAdapter = http.defaults.adapter
assert.equal(typeof mockAdapter, 'function')
const admin = { viewMode: 'ADMIN' }
const slot = { weekday: 1, openTime: '08:00:17', closeTime: '09:01:22', isEnabled: false }
const response = data => ({ status: 200, data })
const fail = (status, code) => Promise.reject({ response: { status, data: { code, message: '操作失败' } } })

beforeEach(() => {
  http.defaults.adapter = mockAdapter
  auth.switchRole('SUPER_ADMIN')
})

// 挂载管理页的实际 setup / watch / 生命周期，跳过与数据交互无关的视觉渲染。
async function mount(t, name, registerCleanup = fn => t.after(fn)) {
  const view = (await load('modules/d-space/views/' + name + 'AdminView.vue')).default
  const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {} })
  const app = renderer.createApp({ ...view, render: () => null })
  app.use(pinia)
  app.provide(ssrContextKey, {})
  app.mount({})
  registerCleanup(() => app.unmount())
  await setImmediate()
  return app._instance.setupState
}

test('全部 13 条外部路径、请求体、查询参数及无参数兼容', async () => {
  const calls = []
  http.defaults.adapter = async config => {
    calls.push([config.method, config.baseURL + config.url, config.params ?? JSON.parse(config.data)])
    return response({})
  }
  const q = { ...admin, status: 'DISABLED', page: 2, size: 10 }
  const room = roomPayload(db.rooms[0])
  const seat = { seatNo: '007', hasFixedSocket: true, hasTrackSocket: false }
  const change = { status: 'DISABLED', reason: '检修' }
  const times = { ...admin, weekday: 1, isEnabled: false }
  await api.listRooms(q)
  await api.getRoom(1, admin)
  await api.createRoom(room)
  await api.updateRoom(1, room)
  await api.updateRoomStatus(1, change)
  await api.listSeats(1, q)
  await api.getSeat(2, admin)
  await api.createSeat(1, seat)
  await api.batchCreateSeats(1, [seat])
  await api.updateSeat(2, seat)
  await api.updateSeatStatus(2, change)
  await api.listOpeningTimes(1, times)
  await api.replaceOpeningTimes(1, [slot])
  await api.getRoom(1)
  await api.listSeats(1)
  await api.listOpeningTimes(1)
  assert.deepEqual(calls, [
    ['get', '/api/v1/rooms', q], ['get', '/api/v1/rooms/1', admin],
    ['post', '/api/v1/rooms', room], ['put', '/api/v1/rooms/1', room],
    ['patch', '/api/v1/rooms/1/status', change], ['get', '/api/v1/rooms/1/seats', q],
    ['get', '/api/v1/seats/2', admin], ['post', '/api/v1/rooms/1/seats', seat],
    ['post', '/api/v1/rooms/1/seats/batch', { seats: [seat] }], ['put', '/api/v1/seats/2', seat],
    ['patch', '/api/v1/seats/2/status', change], ['get', '/api/v1/rooms/1/opening-times', times],
    ['put', '/api/v1/rooms/1/opening-times', { slots: [slot] }],
    ['get', '/api/v1/rooms/1', {}], ['get', '/api/v1/rooms/1/seats', {}],
    ['get', '/api/v1/rooms/1/opening-times', {}],
  ])
})

test('Mock 范围、完整 PUT、幂等、注销、整周替换和批量原子性', async () => {
  const body = { ...roomPayload(db.rooms[0]), roomCode: 'MOCK-TEST', departmentId: 1 }
  const room = await api.createRoom(body)
  await assert.rejects(api.updateRoom(room.id, { roomName: '新' }), { code: 'VALIDATION_ERROR' })
  const updated = await api.updateRoom(room.id, { ...body, departmentId: null, floor: null, building: null })
  assert.equal(updated.departmentId, null)
  const seat = await api.createSeat(room.id, { seatNo: '001' })
  assert.equal(seat.hasFixedSocket, false)
  await assert.rejects(api.updateSeat(seat.id, { seatNo: '002' }), { code: 'VALIDATION_ERROR' })
  await assert.rejects(api.batchCreateSeats(room.id, [{ seatNo: '002' }, { seatNo: '001' }]), { code: 'SEAT_NO_DUPLICATE' })
  assert.equal((await api.listSeats(room.id, admin)).total, 1)
  await api.updateSeat(seat.id, { seatNo: '002', hasFixedSocket: false, hasTrackSocket: true })
  assert.equal((await api.getSeat(seat.id, admin)).seatNo, '002')
  await api.replaceOpeningTimes(room.id, [slot])
  assert.equal((await api.listOpeningTimes(room.id, { ...admin, isEnabled: false })).items[0].openTime, slot.openTime)
  await assert.rejects(api.replaceOpeningTimes(room.id, [slot, slot]), { code: 'OPENING_TIME_DUPLICATE' })
  assert.equal((await api.getRoom(room.id, admin)).openingTimes[0].isEnabled, false)
  assert.deepEqual(await api.replaceOpeningTimes(room.id, []), { items: [] })
  await api.updateSeatStatus(seat.id, { status: 'DISABLED', reason: '原原因' })
  assert.equal((await api.updateSeatStatus(seat.id, { status: 'DISABLED', reason: '新原因' })).statusReason, '原原因')
  await api.updateRoomStatus(room.id, { status: 'RETIRED', reason: '注销' })
  await assert.rejects(api.updateRoomStatus(room.id, { status: 'NORMAL' }), { code: 'ROOM_RETIRED' })
  assert.equal((await api.getSeat(seat.id, admin)).roomStatus, 'RETIRED')
  auth.switchRole('STUDENT')
  await assert.rejects(api.listRooms(admin), { code: 'AUTH_FORBIDDEN' })
  await assert.rejects(api.getRoom(room.id), { code: 'AUTH_FORBIDDEN' })
  assert.ok((await api.listRooms()).items.every(r => r.status === 'NORMAL'))
})

test('起始编号由管理员指定，保留前导零，校验批量及长度边界', () => {
  const batch = { start: '0009', prefix: 'A-', count: 200, hasFixedSocket: false, hasTrackSocket: true }
  assert.equal(batchPayload(batch)[1].seatNo, 'A-0010')
  for (const values of [{ start: '' }, { start: '9'.repeat(32) }, { count: 201 }, { count: 0 }]) {
    assert.throws(() => batchPayload({ ...batch, ...values }))
  }
})

test('禁用时段不计入重叠，禁止重复和跨日，允许相邻', () => {
  const enabled = { ...slot, isEnabled: true }
  const other = { ...enabled, openTime: '07:00:00', closeTime: '10:00:00' }
  assert.equal(slotError([slot, other]), undefined)
  assert.equal(slotError([enabled, other]).code, 'OPENING_TIME_OVERLAP')
  assert.equal(slotError([enabled, slot]).code, 'OPENING_TIME_DUPLICATE')
  assert.equal(slotError([{ ...other, closeTime: enabled.openTime }, enabled]), undefined)
  assert.equal(slotError([{ ...slot, closeTime: '00:00:00' }]).code, 'OPENING_TIME_INVALID_RANGE')
  assert.equal(slotError([{ ...slot, weekday: 8 }]).status, 400)
})

test('管理页跨 100 条空间及座位，任一插座含双插座且不重复', async t => {
  const addRooms = Array.from({ length: 105 }, (_, i) => ({ ...db.rooms[0], id: 2000 + i, roomCode: 'PAGE-' + i }))
  const addSeats = Array.from({ length: 133 }, (_, i) => ({
    ...db.seats[0], roomId: 2104, id: 3000 + i, seatNo: String(i).padStart(3, '0'),
    hasFixedSocket: i % 2 === 0, hasTrackSocket: i % 3 === 0,
  }))
  addRooms[0].status = 'RETIRED'
  db.rooms.push(...addRooms)
  db.seats.push(...addSeats)
  t.after(() => {
    db.rooms.splice(-addRooms.length)
    db.seats.splice(-addSeats.length)
  })
  const view = await mount(t, 'Seat')
  await view.loadRooms()
  assert.equal(view.rooms.length, db.rooms.length)
  assert.ok(view.rooms.some(r => r.status === 'DISABLED'))
  assert.ok(view.rooms.some(r => r.status === 'RETIRED'))
  view.roomId = 2104
  await view.changePage(7)
  assert.equal(view.rows.at(-1).seatNo, '132')
  view.socketOnly = true
  await view.loadSeats()
  const expected = addSeats.filter(s => s.hasFixedSocket || s.hasTrackSocket)
  const ids = []
  for (let page = 1; page <= Math.ceil(view.total / 20); page++) {
    view.changePage(page)
    ids.push(...view.rows.map(row => row.id))
  }
  assert.deepEqual(ids, expected.map(s => s.id))
  view.openBatch()
  assert.equal(view.batch.start, '')
})

test('空间查询重置页码，读取失败或未完成不能全量保存，保留秒和禁用状态', async t => {
  const writes = []
  const success = t.mock.method(ElMessage, 'success', () => {})
  const errors = t.mock.method(ElMessage, 'error', () => {})
  let read
  http.defaults.adapter = async config => {
    if (config.method === 'get') assert.equal(config.params.viewMode, 'ADMIN')
    if (config.url === '/rooms') return response({ items: [], ...config.params, total: 120 })
    if (config.method === 'get') return read()
    writes.push(JSON.parse(config.data))
    return fail(503, 'AUDIT_UNAVAILABLE')
  }
  const view = await mount(t, 'Room')
  await view.load(5)
  view.keyword = 'A'
  await nextTick()
  await setImmediate()
  assert.equal(view.result.page, 1)
  assert.equal(view.result.keyword, 'A')
  read = () => fail(403, 'AUTH_FORBIDDEN')
  await view.openOpening({ id: 3 })
  await view.saveOpening()
  assert.match(view.openingError, /AUTH_FORBIDDEN/)
  const pending = Promise.withResolvers()
  read = () => pending.promise
  const stale = view.openOpening({ id: 3 })
  await view.saveOpening()
  await setImmediate()
  assert.equal(writes.length, 0)
  read = () => response({ items: [{ ...slot, roomId: 4 }] })
  await view.openOpening({ id: 4 })
  pending.resolve(response({ items: [] }))
  await stale
  view.addSlot()
  await view.saveOpening()
  assert.deepEqual(writes[0].slots[0], slot)
  assert.equal(view.openingSlots.length, 2)
  assert.equal(view.openingVisible, true)
  assert.equal(view.saving, false)
  assert.match(errors.mock.calls[0].arguments[0], /AUDIT_UNAVAILABLE/)
  assert.equal(success.mock.callCount(), 0)
})

test('座位快速切换、完整更新、防重复提交、409 和刷新失败', async t => {
  const success = t.mock.method(ElMessage, 'success', () => {})
  const errors = t.mock.method(ElMessage, 'error', () => {})
  const pending = Promise.withResolvers()
  const writes = []
  let failure = true
  let refreshError = false
  http.defaults.adapter = async config => {
    if (config.url === '/rooms') return response({ items: [{ id: 1 }, { id: 2 }], total: 2, page: 1, size: 100 })
    if (config.url === '/rooms/1/seats') return pending.promise
    if (config.method === 'get') {
      if (refreshError) return fail(404, 'ROOM_NOT_FOUND')
      return response({ items: [{ ...db.seats[0], roomId: 2 }], total: 1, page: 1, size: 20 })
    }
    writes.push(JSON.parse(config.data))
    if (failure) return fail(409, 'SEAT_NO_DUPLICATE')
    refreshError = true
    return response({})
  }
  const view = await mount(t, 'Seat')
  view.roomId = 2
  await setImmediate()
  pending.resolve(response({ items: [{ roomId: 1 }], total: 1 }))
  await setImmediate()
  assert.equal(view.rows[0].roomId, 2)
  view.openEdit(view.rows[0])
  view.editForm.seatNo = '005'
  await Promise.all([view.saveEdit(), view.saveEdit()])
  assert.deepEqual(writes, [{ seatNo: '005', hasFixedSocket: true, hasTrackSocket: false }])
  assert.equal(view.rows[0].seatNo, '001')
  assert.match(errors.mock.calls[0].arguments[0], /SEAT_NO_DUPLICATE/)
  assert.equal(success.mock.callCount(), 0)
  failure = false
  await view.saveEdit()
  assert.equal(success.mock.callCount(), 1)
  assert.equal(errors.mock.callCount(), 1)
  assert.match(view.error, /ROOM_NOT_FOUND/)
  assert.equal(view.saving, false)
})

test('注销二次确认可取消，M1 和预约冲突不产生成功提示', async t => {
  const success = t.mock.method(ElMessage, 'success', () => {})
  const errors = t.mock.method(ElMessage, 'error', () => {})
  t.mock.method(ElMessageBox, 'prompt', async () => ({ value: '原因' }))
  let cancel = true
  t.mock.method(ElMessageBox, 'confirm', async () => { if (cancel) throw 'cancel' })
  let count = 0
  http.defaults.adapter = async config => {
    if (config.method === 'get') return response({ items: [], total: 0 })
    count++
    return count === 1 ? fail(409, 'ROOM_HAS_ACTIVE_RESERVATIONS') : fail(503, 'M1_UNAVAILABLE')
  }
  const view = await mount(t, 'Room')
  await view.changeStatus(db.rooms[0], 'RETIRED')
  assert.equal(count, 0)
  assert.equal(errors.mock.callCount(), 0)
  cancel = false
  await view.changeStatus(db.rooms[0], 'RETIRED')
  await view.changeStatus(db.rooms[0], 'DISABLED')
  assert.match(errors.mock.calls[0].arguments[0], /ROOM_HAS_ACTIVE_RESERVATIONS/)
  assert.match(errors.mock.calls[1].arguments[0], /M1_UNAVAILABLE/)
  assert.equal(success.mock.callCount(), 0)
})

test('Mock 校验凭证、分页、编号大小写和插座布尔字段', async () => {
  localStorage.delete('cr_access_token')
  await assert.rejects(api.listRooms(admin), { code: 'AUTH_TOKEN_MISSING' })
  auth.switchRole('SUPER_ADMIN')
  await assert.rejects(api.listRooms({ ...admin, size: 101 }), { code: 'VALIDATION_ERROR' })
  await assert.rejects(api.updateSeat(1001, { seatNo: '001', hasFixedSocket: null, hasTrackSocket: true }),
    { code: 'VALIDATION_ERROR' })
  const room = await api.createRoom({ ...roomPayload(db.rooms[0]), roomCode: 'CASE-TEST' })
  const data = await api.batchCreateSeats(room.id, [{ seatNo: 'a01' }, { seatNo: 'A01', hasTrackSocket: true }])
  assert.equal(data.items.length, 2)
  const page = await api.listSeats(room.id, { ...admin, hasFixedSocket: false, hasTrackSocket: true })
  assert.deepEqual(page.items.map(item => item.seatNo), ['A01'])
  assert.deepEqual([page.page, page.size, page.total], [1, 20, 1])
  assert.match(page.items[0].createdAt, /\+08:00$/)
})

test('院系数组、显式清空可空字段及清空整周前取消确认', async t => {
  const writes = []
  t.mock.method(ElMessage, 'success', () => {})
  t.mock.method(ElMessageBox, 'confirm', async () => { throw 'cancel' })
  http.defaults.adapter = async config => {
    if (config.method === 'put') {
      writes.push(JSON.parse(config.data))
      return response({})
    }
    if (config.url === '/departments') return response([{ departmentId: 1, departmentName: '计算机学院' }])
    return response({ items: [], page: 1, size: 20, total: 0 })
  }
  const view = await mount(t, 'Room')
  view.openEdit({ ...db.rooms[0], departmentId: 1 })
  await setImmediate()
  assert.equal(view.departments[0].departmentId, 1)
  view.form.departmentId = undefined
  view.form.floor = undefined
  view.form.building = null
  view.formRef = { validate: async () => true }
  await view.saveRoom()
  assert.deepEqual(writes[0], { ...roomPayload(db.rooms[0]), departmentId: null, floor: null, building: null })
  assert.equal(Object.keys(writes[0]).length, 8)
  await view.openOpening(db.rooms[0])
  await view.saveOpening()
  assert.equal(writes.length, 1)
  assert.equal(view.openingVisible, true)
})

// 仅在当前测试内替换演示用户的授权，恢复同一批 Mock 对象和登录身份。
function useRoomManager(t) {
  const user = db.userByUsername('classroom01')
  const roles = user.roles
  const originalRole = auth.roleCode
  const [room, other] = db.rooms
  const rooms = [...db.rooms]
  const original = { ...room }
  const seats = [...db.seats]
  const times = [...db.openingTimes]
  t.after(() => {
    user.roles = roles
    Object.assign(room, original)
    db.rooms.splice(0, db.rooms.length, ...rooms)
    db.seats.splice(0, db.seats.length, ...seats)
    db.openingTimes.splice(0, db.openingTimes.length, ...times)
    auth.switchRole(originalRole)
  })
  user.roles = [{ ...roles[0], scopeType: 'ROOM', scopeRefId: room.id }]
  auth.switchRole('CLASSROOM_ADMIN')
  auth.updateUser({ roles: user.roles })
  return { room, other }
}

function forbidden(request) {
  return assert.rejects(request, error => {
    assert.equal(error.response?.status, 403)
    assert.equal(error.code, 'AUTH_FORBIDDEN')
    return true
  })
}

test('ROOM 教室管理员只能查询授权空间、座位及开放时间', async t => {
  const { room, other } = useRoomManager(t)
  const page = await api.listRooms(admin)
  assert.equal(page.total, 1)
  assert.deepEqual(page.items.map(item => item.id), [room.id])
  assert.equal((await api.getRoom(room.id, admin)).id, room.id)
  const seats = await api.listSeats(room.id, admin)
  assert.ok(seats.items.length && seats.items.every(item => item.roomId === room.id))
  assert.equal((await api.getSeat(seats.items[0].id, admin)).roomId, room.id)
  const times = await api.listOpeningTimes(room.id, admin)
  assert.ok(times.items.length && times.items.every(item => item.roomId === room.id))
  const otherSeat = db.seats.find(s => s.roomId === other.id)
  await forbidden(api.getRoom(other.id, admin))
  await forbidden(api.listSeats(other.id, admin))
  await forbidden(api.getSeat(otherSeat.id, admin))
  await forbidden(api.listOpeningTimes(other.id, admin))
})

test('ROOM 教室管理员只能改空间名称，可管理座位和时段，不能登记空间或注销资源', async t => {
  const { room, other } = useRoomManager(t)
  const fields = roomPayload(room)
  await forbidden(api.createRoom({ ...fields, roomCode: 'CR02-NEW' }))
  const renamed = { ...fields, roomName: '临时名称' }
  assert.equal((await api.updateRoom(room.id, renamed)).roomName, renamed.roomName)
  for (const change of [{ capacity: 80 }, { departmentId: 1 }, { roomCode: 'CR02-EDIT' }]) {
    await forbidden(api.updateRoom(room.id, { ...renamed, ...change }))
  }
  assert.deepEqual(roomPayload(room), renamed)
  const created = await api.createSeat(room.id, { seatNo: 'CR02-01' })
  const seat = await api.updateSeat(created.id, { seatNo: 'CR02-02', hasFixedSocket: true, hasTrackSocket: false })
  assert.equal(seat.seatNo, 'CR02-02')
  assert.equal(seat.hasFixedSocket, true)
  await api.replaceOpeningTimes(room.id, [slot])
  const { items } = await api.listOpeningTimes(room.id, admin)
  assert.equal(items.length, 1)
  assert.equal(items[0].isEnabled, false)
  await forbidden(api.createSeat(other.id, { seatNo: 'CR02-03' }))
  await forbidden(api.replaceOpeningTimes(other.id, []))
  for (const [change, id] of [[api.updateRoomStatus, room.id], [api.updateSeatStatus, seat.id]]) {
    assert.equal((await change(id, { status: 'DISABLED', reason: '检修' })).status, 'DISABLED')
    assert.equal((await change(id, { status: 'NORMAL' })).status, 'NORMAL')
    await forbidden(change(id, { status: 'RETIRED', reason: '注销' }))
  }
  assert.equal(room.status, 'NORMAL')
  assert.equal(db.seats.find(s => s.id === seat.id).status, 'NORMAL')
})

test('空间列表旧请求迟到不能覆盖最新选择或再次请求旧空间的座位', async t => {
  const pending = Promise.withResolvers()
  const seatRequests = []
  const page = ids => response({ items: ids.map(id => ({ id })), page: 1, size: 100, total: ids.length })
  let count = 0
  http.defaults.adapter = async config => {
    if (config.url === '/rooms') {
      count++
      if (count === 2) return pending.promise
      return page(count === 1 ? [1, 2] : [2, 1])
    }
    seatRequests.push(config.url)
    return response({ items: [], total: 0 })
  }
  const view = await mount(t, 'Seat')
  assert.equal(view.roomId, 1)
  const stale = view.loadRooms()
  await setImmediate()
  await view.loadRooms()
  assert.equal(view.roomId, 2)
  pending.resolve(page([1]))
  await stale
  await setImmediate()
  assert.equal(view.roomId, 2)
  assert.deepEqual(view.rooms.map(room => room.id), [2, 1])
  assert.deepEqual(seatRequests, ['/rooms/1/seats', '/rooms/2/seats'])
})

test('空间选择器卸载后不再回填或发起座位请求', async t => {
  const pending = Promise.withResolvers()
  const requests = []
  http.defaults.adapter = async config => {
    requests.push(config.url)
    return pending.promise
  }
  let unmount
  const view = await mount(t, 'Seat', cleanup => { unmount = cleanup })
  unmount()
  pending.resolve(response({ items: [{ id: 2 }], page: 1, size: 100, total: 1 }))
  await setImmediate()
  assert.equal(view.roomId, null)
  assert.equal(view.rooms, null)
  assert.deepEqual(requests, ['/rooms'])
})

// 使用真实 SFC 模板，表格列插槽注入授权行，记录页面实际渲染的操作。
async function actions(name, row) {
  const view = (await load('modules/d-space/views/' + name + 'AdminView.vue')).default
  const buttons = []
  const app = createSSRApp({
    ...view,
    components: {
      ElTable: (_, { slots }) => slots.default(),
      ElTableColumn: (_, { slots }) => slots.default?.({ row }),
      ElButton: (_, { slots }) => {
        const content = slots.default()
        buttons.push(content.map(node => node.children).filter(text => typeof text === 'string').join('').trim())
        return h('button', content)
      },
    },
  })
  app.use(pinia)
  app.use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 1, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  await renderToString(app)
  return buttons
}

test('ROOM 管理页面显示编辑、开放时间和座位登记，隐藏空间登记及两种注销', async t => {
  const { room } = useRoomManager(t)
  const seat = db.seats.find(item => item.roomId === room.id)
  const seatView = await mount(t, 'Seat')
  await seatView.loadRooms()
  assert.equal(seatView.roomId, room.id)
  assert.equal(seatView.canCreate, true)
  const roomActions = await actions('Room', room)
  const seatActions = await actions('Seat', seat)
  assert.ok(roomActions.includes('编辑') && roomActions.includes('开放时间'))
  assert.ok(seatActions.includes('登记座位') && seatActions.includes('编辑属性'))
  assert.ok(!roomActions.includes('登记自习室'))
  for (const buttons of [roomActions, seatActions]) {
    assert.ok(buttons.includes('停用'))
    assert.ok(!buttons.includes('注销'))
  }
  auth.switchRole('SUPER_ADMIN')
  const globalActions = await actions('Room', room)
  assert.ok(globalActions.includes('登记自习室') && globalActions.includes('注销'))
  assert.ok((await actions('Seat', seat)).includes('注销'))
})

test('批量编号预览与开放时间快捷预设正确处理前导零、截断和已有星期', () => {
  assert.equal(previewBatchSeats({ prefix: 'A-', start: '', count: 5 }).valid, false)
  const short = previewBatchSeats({ prefix: 'A-', start: '001', count: 3 })
  assert.equal(short.valid, true)
  assert.equal(short.truncated, false)
  assert.deepEqual(short.samples, ['A-001', 'A-002', 'A-003'])
  const long = previewBatchSeats({ prefix: 'B-', start: '009', count: 10 })
  assert.equal(long.valid, true)
  assert.equal(long.truncated, true)
  assert.deepEqual(long.samples, ['B-009', 'B-010', 'B-011', 'B-018'])
  assert.equal(previewBatchSeats({ prefix: '', start: 'abc', count: 2 }).valid, false)

  const existing = [{ weekday: 3, openTime: '09:00:00', closeTime: '12:00:00', isEnabled: true }]
  const filled = presetOpeningSlots(existing, [1, 2, 3, 4, 5])
  assert.equal(filled.addedCount, 4)
  assert.deepEqual(filled.slots.map(s => s.weekday), [1, 2, 3, 4, 5])
  assert.equal(filled.slots[2].openTime, '09:00:00')
  assert.equal(presetOpeningSlots(filled.slots, [1, 2, 3, 4, 5]).addedCount, 0)
  assert.deepEqual(sortOpeningSlots([
    { weekday: 2, openTime: '14:00:00', closeTime: '18:00:00', isEnabled: true },
    { weekday: 2, openTime: '08:00:00', closeTime: '12:00:00', isEnabled: true },
  ]).map(s => s.openTime), ['08:00:00', '14:00:00'])
})

test('空间管理支持类型筛选、详情抽屉读取汇总及开放时间一键填充', async t => {
  const info = t.mock.method(ElMessage, 'info', () => {})
  const success = t.mock.method(ElMessage, 'success', () => {})
  const view = await mount(t, 'Room')
  await view.load(2)
  view.roomType = 'LIBRARY_STUDY'
  await nextTick()
  await view.load()
  assert.equal(view.page, 1)
  assert.ok(view.result.items.every(r => r.roomType === 'LIBRARY_STUDY'))

  const target = db.rooms[0]
  await view.openDetail(target)
  assert.equal(view.detailVisible, true)
  assert.equal(view.detailData.id, target.id)
  assert.equal(typeof view.detailData.seatSummary.totalSeats, 'number')
  assert.ok(Array.isArray(view.detailData.openingTimes))

  await view.openOpening(target)
  view.openingSlots = [{ weekday: 1, openTime: '08:00:00', closeTime: '12:00:00', isEnabled: true }]
  view.applyOpeningPreset([1, 2, 3, 4, 5])
  assert.deepEqual(view.openingSlots.map(s => s.weekday), [1, 2, 3, 4, 5])
  assert.equal(success.mock.callCount(), 1)
  view.applyOpeningPreset([1, 2, 3, 4, 5])
  assert.equal(info.mock.callCount(), 1)
})

test('座位管理支持按编号筛选与批量登记实时预览', async t => {
  const view = await mount(t, 'Seat')
  await view.loadRooms()
  const room = db.rooms[0]
  const sampleSeat = db.seats.find(s => s.roomId === room.id)
  view.roomId = room.id
  await view.loadSeats()
  view.seatNo = ` ${sampleSeat.seatNo} `
  await view.loadSeats()
  assert.equal(view.page, 1)
  assert.deepEqual(view.rows.map(s => s.seatNo), [sampleSeat.seatNo])

  view.openBatch()
  assert.equal(view.batchPreview.valid, false)
  view.batch.prefix = 'A-'
  view.batch.start = '001'
  view.batch.count = 6
  assert.equal(view.batchPreview.valid, true)
  assert.equal(view.batchPreview.total, 6)
  assert.deepEqual(view.batchPreview.samples, ['A-001', 'A-002', 'A-003', 'A-006'])
})

test('筛选重置与固定/导轨插座独立筛选传递正确查询参数', async t => {
  const roomView = await mount(t, 'Room')
  roomView.keyword = 'A'
  roomView.roomType = 'CLASSROOM'
  roomView.status = 'NORMAL'
  assert.equal(roomView.hasFilters, true)
  roomView.resetFilters()
  assert.equal(roomView.hasFilters, false)
  assert.deepEqual([roomView.keyword, roomView.roomType, roomView.status], ['', '', ''])

  const calls = []
  http.defaults.adapter = async config => {
    if (config.url === '/rooms') return response({ items: [{ id: 1, status: 'NORMAL' }], page: 1, size: 100, total: 1 })
    calls.push(config.params)
    return response({ items: [], page: 1, size: 20, total: 0 })
  }
  const seatView = await mount(t, 'Seat')
  calls.length = 0
  seatView.socketFilter = 'FIXED'
  await setImmediate()
  assert.equal(calls.at(-1).hasFixedSocket, true)
  assert.equal(calls.at(-1).hasTrackSocket, undefined)
  seatView.socketFilter = 'TRACK'
  await setImmediate()
  assert.equal(calls.at(-1).hasTrackSocket, true)
  assert.equal(calls.at(-1).hasFixedSocket, undefined)
  assert.equal(seatView.hasFilters, true)
  seatView.resetFilters()
  assert.equal(seatView.hasFilters, false)
})

test('M1 全局运营管理以 ADMIN 视角分页加载空间', async t => {
  const calls = []
  http.defaults.adapter = async config => {
    calls.push([config.url, config.params])
    if (config.url === '/rooms') {
      assert.equal(config.params.viewMode, 'ADMIN')
      const page = config.params.page
      return response({
        items: [{ id: page, roomName: `空间${page}`, status: 'NORMAL' }],
        page, size: 1, total: 2,
      })
    }
    return response({ items: [], total: 0 })
  }
  const m1Admin = (await load('modules/m1-seat/views/SeatAdminView.vue')).default
  const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {} })
  const app = renderer.createApp({ ...m1Admin, render: () => null })
  app.use(pinia)
  app.provide(ssrContextKey, {})
  app.mount({})
  t.after(() => app.unmount())
  await app._instance.setupState.load()
  assert.deepEqual(app._instance.setupState.rooms.map(r => r.id), [1, 2])
  assert.equal(calls.filter(([url]) => url === '/rooms').length, 2)
})

test('教室管理员刷新预约列表不访问 D-Space 全局空间接口', async t => {
  const auth = useAuthStore()
  auth.switchRole('CLASSROOM_ADMIN')
  const calls = []
  http.defaults.adapter = async config => {
    calls.push(config.url)
    return response({ items: [], total: 0 })
  }
  const page = (await load('modules/m1-seat/views/SeatAdminView.vue')).default
  const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {} })
  const app = renderer.createApp({ ...page, render: () => null })
  app.use(pinia)
  app.provide(ssrContextKey, {})
  app.mount({})
  t.after(() => app.unmount())
  const view = app._instance.setupState
  await view.load()
  assert.ok(!calls.includes('/rooms'))
  assert.deepEqual(view.rooms.map(r => r.id), [...new Set(view.bookings.map(b => b.roomId))])
})
