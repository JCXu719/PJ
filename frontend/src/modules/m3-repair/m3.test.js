import assert from 'node:assert/strict'
import { after, beforeEach, test } from 'node:test'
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
const api = await load('api/m3-repair.js')
const real = await load('modules/m3-repair/service.real.js')
const http = (await load('api/http.js')).default
const response = data => ({ status: 200, data })

let calls = []
beforeEach(() => {
  calls = []
  http.defaults.adapter = async config => {
    calls.push([config.method, config.baseURL + config.url,
      config.params ?? (config.data ? JSON.parse(config.data) : null)])
    return response({ items: [], page: 1, size: 100, total: 0 })
  }
})

test('全部 16 条 M3 API 路径、方法与请求体符合 OpenAPI 契约', async () => {
  const report = {
    roomId: 801, seatId: 901, category: 'LIGHTING', title: '灯具故障',
    locationDetail: '东侧', description: '灯具无法开启', contact: '15500000000',
    requestId: 'm3-test-report-1', attachmentIds: [11],
  }
  await api.listRepairOrders({ view: 'reported', page: 1, size: 20 })
  await api.createRepairOrder(report)
  await api.getRepairOrder(12)
  await api.assignRepairOrder(12, { workerId: 106, note: '排查故障' })
  await api.startRepairOrder(12)
  await api.addRepairProgress(12, { note: '完成检测' })
  await api.completeRepairOrder(12, { result: '更换灯具', attachmentIds: [12] })
  await api.acceptRepairOrder(12, { passed: true })
  await api.designateAcceptor(12, { acceptorId: 105, reason: '管理员接管验收' })
  await api.cancelRepairOrder(12, { reason: '误报' })
  await api.evaluateRepairOrder(12, { score: 5, comment: '已经可用' })
  await api.listRepairWorkers()
  await api.listRepairRooms()
  await api.listRepairSeats(801)

  assert.deepEqual(calls, [
    ['get', '/api/v1/repair-orders', { view: 'reported', page: 1, size: 20 }],
    ['post', '/api/v1/repair-orders', report],
    ['get', '/api/v1/repair-orders/12', null],
    ['post', '/api/v1/repair-orders/12/assign', { workerId: 106, note: '排查故障' }],
    ['post', '/api/v1/repair-orders/12/start', null],
    ['post', '/api/v1/repair-orders/12/progress', { note: '完成检测' }],
    ['post', '/api/v1/repair-orders/12/complete', { result: '更换灯具', attachmentIds: [12] }],
    ['post', '/api/v1/repair-orders/12/acceptance', { passed: true }],
    ['post', '/api/v1/repair-orders/12/acceptor', { acceptorId: 105, reason: '管理员接管验收' }],
    ['post', '/api/v1/repair-orders/12/cancel', { reason: '误报' }],
    ['post', '/api/v1/repair-orders/12/evaluation', { score: 5, comment: '已经可用' }],
    ['get', '/api/v1/repair-workers', null],
    ['get', '/api/v1/repair-rooms', null],
    ['get', '/api/v1/repair-rooms/801/seats', null],
  ])

  calls.length = 0
  http.defaults.adapter = async config => {
    calls.push([config.method, config.baseURL + config.url, config.data])
    return response({ id: 13 })
  }
  await api.uploadRepairAttachment({ name: 'fixture.png' }, 'REPORT')

  const createdUrls = []
  globalThis.URL.createObjectURL = () => 'blob:fixture'
  globalThis.URL.revokeObjectURL = () => {}
  globalThis.document = {
    createElement: () => ({ click: () => createdUrls.push('clicked') }),
  }
  await api.downloadRepairAttachment(12, { id: 13, mimeType: 'image/png' })
  delete globalThis.document

  assert.equal(calls.length, 2)
  assert.equal(calls[0][0], 'post')
  assert.equal(calls[0][1], '/api/v1/repair-attachments')
  assert.equal(calls[1][0], 'get')
  assert.equal(calls[1][1], '/api/v1/repair-orders/12/attachments/13')
  assert.deepEqual(createdUrls, ['clicked'])
})

test('service.real.js 按 view 区分工单队列并映射后端状态与动作', async () => {
  const rawOrder = {
    id: 1, status: 'PENDING_DISPATCH', category: 'LIGHTING', escalated: true,
    timeline: [{ action: 'ASSIGN' }, { action: 'ESCALATE' }, { action: 'CUSTOM' }],
  }
  http.defaults.adapter = async config => {
    calls.push([config.method, config.baseURL + config.url, config.params ?? null])
    return response({ items: [{ ...rawOrder, view: config.params?.view ?? 'visible' }] })
  }

  const all = await real.listAllTickets()
  const mine = await real.listMyTickets()
  const assigned = await real.listWorkerTickets()
  const acceptance = await real.listAcceptanceTickets()

  assert.deepEqual(calls.map(c => c[2]?.view ?? null), [null, 'reported', 'assigned', 'acceptance'])
  assert.equal(all[0].status, 'PENDING_ASSIGN')
  assert.equal(all[0].faultType, '照明设备')
  assert.equal(all[0].escalateLevel, 1)
  assert.deepEqual(all[0].timeline.map(e => e.action), ['派单', '超时升级', 'CUSTOM'])
  assert.equal(mine[0].view, 'reported')
  assert.equal(assigned[0].view, 'assigned')
  assert.equal(acceptance[0].view, 'acceptance')
})

test('service.real.js 创建报修时映射中文故障类型并保留 requestId 幂等键', async () => {
  http.defaults.adapter = async config => {
    calls.push([config.method, config.baseURL + config.url,
      config.params ?? (config.data ? JSON.parse(config.data) : null)])
    return response({
      id: 1, status: 'PENDING_DISPATCH', category: 'FURNITURE', requestId: 'm3-ui-1',
    })
  }
  const ticket = await real.createTicket({
    roomId: 801, seatId: 901, faultType: '桌椅家具', title: '椅子损坏',
    location: '东侧', description: '椅腿断裂', contact: '15500000000',
    requestId: 'm3-ui-1', attachmentIds: [11],
  })
  assert.deepEqual(calls[0], ['post', '/api/v1/repair-orders', {
    roomId: 801, seatId: 901, category: 'FURNITURE', title: '椅子损坏',
    locationDetail: '东侧', description: '椅腿断裂', contact: '15500000000',
    requestId: 'm3-ui-1', attachmentIds: [11],
  }])
  assert.equal(ticket.faultType, '桌椅家具')
  assert.equal(ticket.status, 'PENDING_ASSIGN')
})

test('service.real.js 状态变更请求体严格对齐契约，不附带 actorName', async () => {
  await real.startRepair(12, '维修员')
  await real.addProgress(12, '完成检测', '维修员')
  await real.submitCompletion(12, '更换灯具', '维修员', [12])
  await real.acceptTicket(12, false, '仍有闪烁', '管理员')
  await real.cancelTicket(13, '误报', '学生')
  await real.takeOverAcceptance(12, 105, '管理员接管验收')

  assert.deepEqual(calls, [
    ['post', '/api/v1/repair-orders/12/start', null],
    ['post', '/api/v1/repair-orders/12/progress', { note: '完成检测' }],
    ['post', '/api/v1/repair-orders/12/complete', { result: '更换灯具', attachmentIds: [12] }],
    ['post', '/api/v1/repair-orders/12/acceptance', { passed: false, note: '仍有闪烁' }],
    ['post', '/api/v1/repair-orders/13/cancel', { reason: '误报' }],
    ['post', '/api/v1/repair-orders/12/acceptor', { acceptorId: 105, reason: '管理员接管验收' }],
  ])
})

test('service.real.js 维修人员、附件 ID 与队列统计正确映射', async () => {
  http.defaults.adapter = async config => {
    if (config.url === '/repair-workers') {
      return response([{ id: 106, realName: '张师傅' }])
    }
    if (config.url === '/repair-attachments') {
      return response({ id: 31 })
    }
    return response({ id: 1, status: 'PROCESSING' })
  }

  assert.deepEqual(await real.listWorkers(), [{ id: 106, name: '张师傅' }])
  assert.equal(await real.uploadAttachment({ name: 'a.png' }, 'RESULT'), 31)

  const now = Date.now()
  http.defaults.adapter = async () => response({
    items: [
      { id: 1, status: 'PENDING_DISPATCH', deadline: new Date(now + 60000).toISOString() },
      { id: 2, status: 'PENDING_REPAIR', deadline: new Date(now + 60000).toISOString() },
      { id: 3, status: 'REPAIRING', deadline: new Date(now - 60000).toISOString() },
      { id: 4, status: 'PENDING_ACCEPTANCE', deadline: new Date(now - 60000).toISOString() },
      { id: 5, status: 'COMPLETED', deadline: new Date(now - 60000).toISOString() },
    ],
  })
  await real.listAllTickets()
  assert.deepEqual(real.ticketStats(), {
    pendingAssign: 1, repairing: 2, pendingAcceptance: 1, completed: 1, overdue: 1,
  })
})
