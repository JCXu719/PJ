import routes from './routes.js'
import assert from 'node:assert/strict'
import { after, beforeEach, test } from 'node:test'
import { campusClock, choices, windows } from './bookingHours.js'
import { createServer } from 'vite'

process.env.VITE_USE_MOCK = 'false'
const server = await createServer({
  server: { middlewareMode: true, ws: false, watch: null },
  optimizeDeps: { noDiscovery: true, include: [] },
  appType: 'custom',
})
after(() => server.close())

globalThis.localStorage = new Map()
localStorage.getItem = localStorage.get
localStorage.setItem = localStorage.set

const load = path => server.ssrLoadModule('/src/' + path)
const api = await load('api/m1-seat.js')
const real = await load('modules/m1-seat/service.real.js')
const http = (await load('api/http.js')).default
const response = data => ({ status: 200, data })

let calls = []
beforeEach(() => {
  calls = []
  http.defaults.adapter = async config => {
    calls.push([config.method, config.baseURL + config.url, config.params ?? (config.data ? JSON.parse(config.data) : null)])
    return response({ items: [], page: 1, size: 100, total: 0 })
  }
})

test('全部 11 条 M1 API 路径、方法与参数符合 OpenAPI 契约', async () => {
  const req = { roomId: 101, seatId: 1001, date: '2026-12-25', start: '09:00', end: '12:00', requestKey: 'k1' }
  await api.listReservations({ viewMode: 'SELF', page: 1, size: 20 })
  await api.createReservation(req)
  await api.cancelReservation(5, { reason: '计划变更' })
  await api.cancelReservationByAdmin(6, { reason: '检修' })
  await api.checkinReservation(7, { code: '012345' })
  await api.listOccupiedSeats({ date: '2026-12-25', start: '09:00', end: '12:00' })
  await api.getReservationCredit(101)
  await api.getRoomCheckinCode(101)
  await api.getReservationStats({ dateFrom: '2026-12-18', dateTo: '2026-12-25' })
  await api.listViolations({ viewMode: 'ADMIN', page: 1, size: 20 })
  await api.correctViolation(9, { reason: '误记更正' })

  assert.deepEqual(calls, [
    ['get', '/api/v1/reservations', { viewMode: 'SELF', page: 1, size: 20 }],
    ['post', '/api/v1/reservations', req],
    ['post', '/api/v1/reservations/5/cancel', { reason: '计划变更' }],
    ['post', '/api/v1/reservations/6/admin-cancel', { reason: '检修' }],
    ['post', '/api/v1/reservations/7/checkin', { code: '012345' }],
    ['get', '/api/v1/reservations/occupied-seats', { date: '2026-12-25', start: '09:00', end: '12:00' }],
    ['get', '/api/v1/reservations/credit', { userId: 101 }],
    ['get', '/api/v1/rooms/101/checkin-code', null],
    ['get', '/api/v1/reservations/stats', { dateFrom: '2026-12-18', dateTo: '2026-12-25' }],
    ['get', '/api/v1/violations', { viewMode: 'ADMIN', page: 1, size: 20 }],
    ['patch', '/api/v1/violations/9/correct', { reason: '误记更正' }],
  ])
})

test('service.real.js 正确区分个人座位占用与整室维修/M2 封锁', async () => {
  http.defaults.adapter = async () => response({
    items: [{ roomId: 101, seatId: 1001, source: 'M1' }],
    blockedRoomIds: [102],
  })
  const scope = { date: '2026-12-25', start: '09:00', end: '12:00' }
  await real.refreshOccupiedSeats(scope)
  assert.deepEqual(real.getOccupiedSeatIds({ roomId: 101, ...scope }), [1001])
  assert.equal(real.isRoomBlocked(101, scope), false)
  assert.equal(real.isRoomBlocked(102, scope), true)
})

test('service.real.js 预约列表按 viewMode 区分并支持多页收集', async () => {
  const seen = []
  http.defaults.adapter = async config => {
    seen.push(config.params)
    const p = config.params.page
    return response({ items: [{ id: p }], page: p, size: 1, total: 2 })
  }
  const selfItems = await real.listBookings()
  assert.deepEqual(selfItems.map(i => i.id), [1, 2])
  assert.equal(seen[0].viewMode, 'SELF')

  const adminItems = await real.listAllBookings({ roomId: 101 })
  assert.deepEqual(adminItems.map(i => i.id), [1, 2])
  assert.equal(seen[2].viewMode, 'ADMIN')
  assert.equal(seen[2].roomId, 101)
})

test('service.real.js 签到码保留前导零且统计接口直连服务端聚合', async () => {
  http.defaults.adapter = async config => {
    if (config.url === '/rooms/101/checkin-code') {
      return response({ roomId: 101, code: '003819' })
    }
    if (config.url === '/reservations/stats') {
      assert.deepEqual(config.params, { dateFrom: '2026-12-18', dateTo: '2026-12-25' })
      return response({ items: [{ roomId: 101, roomName: '一教 A101', total: 4, checkedIn: 3, cancelled: 1, noShow: 0, checkinRate: 75 }] })
    }
    return response({})
  }
  const now = new Date('2026-12-24T09:10:00+08:00')
  const code = await real.refreshCheckinCode(101, now)
  assert.equal(code, '003819')
  assert.equal(real.getCheckinCode(101, now), '003819')

  const stats = await real.getStats(null, ['2026-12-18', '2026-12-25'])
  assert.equal(stats.length, 1)
  assert.equal(stats[0].checkinRate, 75)
})

const monday = campusClock(new Date('2026-12-28T06:48:00Z'))
const slot = (openTime, closeTime, weekday = 1, isEnabled = true) => ({ weekday, openTime, closeTime, isEnabled })

test('下午只提供未来整点，结束时间最多延后四小时', () => {
  const plan = choices([slot('07:00', '22:00')], monday.dates[0], monday)
  assert.equal(Object.keys(plan)[0], '15:00')
  assert.deepEqual(plan['15:00'], ['16:00', '17:00', '18:00', '19:00'])
  assert.deepEqual(plan['21:00'], ['22:00'])
})

test('按星期选择开放时间，停用和未配置日期无可选时段', () => {
  const slots = [slot('07:00', '22:00'), slot('09:00', '11:00', 2, false)]
  assert.deepEqual(choices(slots, monday.dates[1], monday), {})
  assert.deepEqual(choices([], monday.dates[2], monday), {})
})

test('合并相邻开放时间，但不跨越一秒的间隔', () => {
  const slots = [slot('17:00', '18:00'), slot('14:00', '17:00'), slot('18:00:01', '20:00')]
  assert.equal(windows(slots, monday.dates[0]).length, 2)
  const plan = choices(slots, monday.dates[0], monday)
  assert.deepEqual(plan['16:00'], ['17:00','18:00'])
  assert.equal(plan['18:00'], undefined)
})

test('北京时间跨周日，保留合法整点且拒绝跨日', () => {
  const clock = campusClock(new Date('2026-12-26T16:00:00Z'))
  assert.equal(clock.dates[0], '2026-12-27')
  const plan = choices([slot('00:00','23:59',7)], clock.dates[0], clock)
  assert.ok(plan['00:00'])
  assert.equal(plan['23:00'], undefined)
})

test('慢响应不得覆盖后来选择的时段占用和整室限制', async () => {
  let resolveOld
  http.defaults.adapter = async config => config.params.start === '15:00'
    ? new Promise(resolve => { resolveOld = resolve })
    : response({ items: [{roomId: 10,seatId: 30}], blockedRoomIds: [11] })
  const current = {roomId: 10,date: monday.dates[0], start: '16:00',end: '17:00'}
  const old = real.refreshOccupiedSeats({...current,start:'15:00'})
  await real.refreshOccupiedSeats(current)
  resolveOld(response({items: []}))
  await old
  assert.deepEqual(real.getOccupiedSeatIds(current), [30])
  assert.equal(real.isRoomBlocked(11, current), true)
})

test('签到码页沿用预约管理角色白名单，学生仍可从我的预约签到', () => {
  const roles = path => routes.find(route => route.path === path).meta.roles
  assert.deepEqual(roles('/checkin-code'), ['CLASSROOM_ADMIN', 'OPERATION_ADMIN', 'SUPER_ADMIN'])
  assert.deepEqual(roles('/bookings'), ['STUDENT'])
})

async function dashboard(t, roleCode) {
  const { createPinia } = await import('pinia')
  const { createRenderer, ssrContextKey } = await import('vue')
  const { createRouter, createMemoryHistory } = await import('vue-router')
  const pinia = createPinia()
  const { useAuthStore } = await load('stores/auth.js')
  useAuthStore(pinia).user = { roles: [{ roleCode }] }
  const routes = []
  for (const mod of ['m2-classroom', 'm3-repair', 'd-notify-audit']) {
    routes.push(...(await load('modules/' + mod + '/routes.js')).default)
  }
  const router = createRouter({ history: createMemoryHistory(), routes })
  const page = (await load('views/admin/AdminDashboardView.vue')).default
  const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {} })
  const app = renderer.createApp({ ...page, render: () => null })
  app.use(pinia)
  app.use(router)
  app.provide(ssrContextKey, {})
  app.mount({})
  t.after(() => app.unmount())
  await new Promise(resolve => setImmediate(resolve))
  return app._instance.setupState
}

test('教室管理员工作台不发起审计或维修派单查询', async t => {
  const view = await dashboard(t, 'CLASSROOM_ADMIN')
  assert.equal(view.canApprove, true)
  assert.deepEqual(calls.map(c => c[1]), ['/api/v1/classroom-applications'])
})

test('维修接口异常时运营工作台仍显示审计且不请求审批队列', async t => {
  http.defaults.adapter = async config => {
    calls.push(config.url)
    if (config.url === '/repair-orders') throw new Error('unavailable')
    return response({ items: [{ id: 17 }] })
  }
  const view = await dashboard(t, 'OPERATION_ADMIN')
  assert.deepEqual(calls.sort(), ['/audit-logs', '/repair-orders'])
  assert.equal(view.auditLogs[0].id, 17)
  assert.deepEqual(view.warnings, ['维修调度：数据暂不可用'])
})

async function violationView(t, roleCode) {
  const { createPinia } = await import('pinia')
  const { createRenderer, ssrContextKey } = await import('vue')
  const pinia = createPinia()
  const { useAuthStore } = await load('stores/auth.js')
  useAuthStore(pinia).user = { id: 101, roles: [{ roleCode }] }
  const page = (await load('modules/m1-seat/views/ViolationRecords.vue')).default
  const renderer = createRenderer({ createComment: () => ({}), insert() {}, remove() {}, parentNode() {} })
  const app = renderer.createApp({ ...page, render: () => null }, { bookings: [], admin: roleCode !== 'STUDENT' })
  app.use(pinia)
  app.provide(ssrContextKey, {})
  app.mount({})
  t.after(() => app.unmount())
  return app._instance.setupState
}

test('学生违约查询只使用 SELF，分页不传指定学生 ID', async t => {
  const view = await violationView(t, 'STUDENT')
  await view.open()
  view.student = '999'
  view.status = 'REVOKED'
  await view.search()
  assert.deepEqual(calls[1], ['get', '/api/v1/violations', { viewMode: 'SELF', status: 'REVOKED', page: 1, size: 10 }])
  assert.equal(view.canCorrect({ status: 'VALID' }), false)
})

test('管理员筛选违约时按学生 ID 和状态查询，禁止普通管理角色更正', async t => {
  for (const role of ['CLASSROOM_ADMIN', 'OPERATION_ADMIN']) {
    const view = await violationView(t, role)
    view.student = '201'
    view.status = 'VALID'
    await view.search()
    assert.deepEqual(calls.at(-1)[2], { viewMode: 'ADMIN', studentId: 201, status: 'VALID', page: 1, size: 10 })
    assert.equal(view.canCorrect({ status: 'VALID' }), false)
  }
})

test('超级管理员提交更正原因后刷新列表，已撤销记录不可重复更正', async t => {
  const { ElMessageBox, ElMessage } = await import('element-plus')
  const view = await violationView(t, 'SUPER_ADMIN')
  assert.notEqual(view.validateReason('   '), true)
  assert.notEqual(view.validateReason('核'.repeat(256)), true)
  assert.equal(view.validateReason('核'.repeat(255)), true)
  t.mock.method(ElMessageBox, 'prompt', async () => ({ value: ' 设备故障 ' }))
  t.mock.method(ElMessage, 'success', () => {})
  await view.open()
  const record = { id: 9, reservationId: 30, studentId: 101, status: 'VALID' }
  await view.correct(record)
  await view.correct({ ...record, status: 'REVOKED' })
  assert.deepEqual(calls.map(c => c[0]), ['get', 'patch', 'get'])
  assert.deepEqual(calls[1], ['patch', '/api/v1/violations/9/correct', { reason: '设备故障' }])
})

test('只剩一条有效记录的末页在更正后回退到上一页', async t => {
  const view = await violationView(t, 'SUPER_ADMIN')
  http.defaults.adapter = async ({ params }) => response({
    items: params.page === 1 ? [{ id: 1, status: 'VALID' }] : [], total: 10,
  })
  await view.load(2)
  assert.equal(view.page, 1)
  assert.equal(view.items[0].id, 1)
})

test('楼宇楼层联动过滤支持零层、地下楼层和跨校区同名楼宇', async () => {
  const { locationOptions, matchesLocation } = await import('./roomFilters.js')
  const rooms = [0, -1, 10, 2, 2, null].map(floor => ({ campus: '东', building: '一教', floor }))
  assert.deepEqual(locationOptions(rooms, 'floor'), [-1, 0, 2, 10])
  assert.equal(rooms.filter(r => matchesLocation(r, '东', '一教', 0)).length, 1)
  assert.equal(matchesLocation(rooms[0], '西', '一教', 0), false)
  assert.equal(matchesLocation(rooms[0], '东', '二教'), false)
  assert.equal(matchesLocation(rooms[1], '', '', -1), true)
})

test('上海时间跨日整点清空旧码，拒绝过期、串教室和异常响应', async () => {
  const at = new Date('2026-12-28T15:59:59Z')
  const next = new Date('2026-12-28T16:00:00Z')
  const data = { roomId: 73, code: '000037', validUntil: next.toISOString() }
  http.defaults.adapter = async () => response(data)
  assert.equal(await real.refreshCheckinCode(73, at), '000037')
  assert.equal(real.getCheckinCode(73, next), '------')
  await assert.rejects(real.refreshCheckinCode(73, next))
  await assert.rejects(real.refreshCheckinCode(74, at))
  data.code = '123'
  await assert.rejects(real.refreshCheckinCode(73, at))
})
