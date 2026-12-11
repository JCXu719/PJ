import { DEMO_PASSWORD, ROLE_LIST } from '@/constants/roles'

const minutesAgo = (m) => new Date(Date.now() - m * 60000).toISOString()
const minutesLater = (m) => new Date(Date.now() + m * 60000).toISOString()

export const departments = [
  { departmentId: 1, departmentCode: 'CS', departmentName: '计算机学院' },
  { departmentId: 2, departmentCode: 'SE', departmentName: '软件工程系' },
  { departmentId: 3, departmentCode: 'LIB', departmentName: '图书馆' },
  { departmentId: 4, departmentCode: 'CLASS', departmentName: '教学楼管理科' },
  { departmentId: 5, departmentCode: 'LOG', departmentName: '后勤保障部' },
  { departmentId: 6, departmentCode: 'MAINT', departmentName: '物业维修中心' },
  { departmentId: 7, departmentCode: 'IT', departmentName: '信息化办公室' },
]

export const roles = ROLE_LIST.map((role, index) => ({
  id: index + 1,
  roleCode: role.code,
  roleName: role.name,
}))

const roleItem = (code, scopeType = 'GLOBAL', scopeRefId = null) => {
  const role = ROLE_LIST.find((item) => item.code === code)
  return { roleCode: role.code, roleName: role.name, scopeType, scopeRefId }
}

const departmentIdOf = (name) => departments.find((item) => item.departmentName === name)?.departmentId ?? 1

const baseUsers = ROLE_LIST.map((role, index) => ({
  id: 101 + index,
  username: role.username,
  password: DEMO_PASSWORD,
  userNo: `2026${String(index + 1).padStart(4, '0')}`,
  realName: role.realName,
  phone: `1380000${String(101 + index).slice(-4)}`,
  email: `${role.username}@campus.edu.cn`,
  departmentId: departmentIdOf(role.department),
  roles: [roleItem(role.code)],
  createdAt: minutesAgo(60 * 24 * 30),
  updatedAt: minutesAgo(60 * 5),
}))

const extraUsers = [
  {
    id: 201,
    username: 'student02',
    password: DEMO_PASSWORD,
    userNo: '20260021',
    realName: '王雨桐',
    phone: '13800000221',
    email: 'student02@campus.edu.cn',
    departmentId: 1,
    roles: [roleItem('STUDENT')],
    createdAt: minutesAgo(60 * 24 * 12),
    updatedAt: minutesAgo(60 * 6),
  },
  {
    id: 202,
    username: 'teacher02',
    password: DEMO_PASSWORD,
    userNo: 'T2026002',
    realName: '李思远',
    phone: '13800000222',
    email: 'teacher02@campus.edu.cn',
    departmentId: 2,
    roles: [roleItem('TEACHER')],
    createdAt: minutesAgo(60 * 24 * 20),
    updatedAt: minutesAgo(60 * 2),
  },
  {
    id: 203,
    username: 'classroom02',
    password: DEMO_PASSWORD,
    userNo: 'C2026002',
    realName: '郑晓岚',
    phone: '13800000223',
    email: 'classroom02@campus.edu.cn',
    departmentId: 4,
    roles: [roleItem('CLASSROOM_ADMIN', 'DEPARTMENT', 1)],
    createdAt: minutesAgo(60 * 24 * 60),
    updatedAt: minutesAgo(60 * 10),
  },
  {
    id: 204,
    username: 'worker02',
    password: DEMO_PASSWORD,
    userNo: 'W2026002',
    realName: '周强',
    phone: '13800000224',
    email: 'worker02@campus.edu.cn',
    departmentId: 6,
    roles: [roleItem('MAINTENANCE_WORKER')],
    createdAt: minutesAgo(60 * 24 * 40),
    updatedAt: minutesAgo(60 * 20),
  },
]

export const users = [...baseUsers, ...extraUsers]

export function departmentOf(id) {
  return departments.find((item) => item.departmentId === id) || null
}

export function toPublicUser(user) {
  if (!user) return null
  const department = departmentOf(user.departmentId)
  return {
    id: user.id,
    username: user.username,
    userNo: user.userNo,
    realName: user.realName,
    phone: user.phone,
    email: user.email,
    department: department
      ? {
          departmentId: department.departmentId,
          departmentCode: department.departmentCode,
          departmentName: department.departmentName,
        }
      : null,
    roles: user.roles,
    createdAt: user.createdAt,
    updatedAt: user.updatedAt,
  }
}

export function userByUsername(username) {
  return users.find((item) => item.username === username) || null
}

export function userById(id) {
  return users.find((item) => item.id === Number(id)) || null
}

export function userByToken(authorization) {
  const token = String(authorization || '').replace(/^Bearer\s+/i, '')
  const match = token.match(/^mock-token-(.+)$/)
  return match ? userByUsername(match[1]) : null
}

// ---------------- 空间与座位 ----------------

const roomSeeds = [
  [101, 'HD-J1-A101', '第一教学楼 A101', '邯郸校区', '第一教学楼', 1, 'CLASSROOM', null, 48, 'NORMAL', null],
  [102, 'HD-J1-A203', '第一教学楼 A203', '邯郸校区', '第一教学楼', 2, 'CLASSROOM', null, 60, 'NORMAL', null],
  [103, 'HD-LIB-3F-01', '图书馆三层自习室', '邯郸校区', '图书馆', 3, 'LIBRARY_STUDY', null, 72, 'NORMAL', null],
  [104, 'HD-LIB-4F-02', '图书馆四层静音自习室', '邯郸校区', '图书馆', 4, 'LIBRARY_STUDY', null, 48, 'NORMAL', null],
  [105, 'FX-J2-B201', '第二教学楼 B201', '枫林校区', '第二教学楼', 2, 'CLASSROOM', 1, 36, 'DISABLED', '空调检修，临时停用'],
  [106, 'HD-J1-A305', '第一教学楼 A305 研讨室', '邯郸校区', '第一教学楼', 3, 'OTHER_STUDY', 2, 24, 'NORMAL', null],
  [107, 'HD-J1-A102', '第一教学楼 A102', '邯郸校区', '第一教学楼', 1, 'CLASSROOM', null, 40, 'NORMAL', null],
  [108, 'HD-LIB-2F-03', '图书馆二层共享自习室', '邯郸校区', '图书馆', 2, 'LIBRARY_STUDY', null, 56, 'NORMAL', null],
]

export const rooms = roomSeeds.map(([id, roomCode, roomName, campus, building, floor, roomType, departmentId, capacity, status, statusReason]) => ({
  id,
  roomCode,
  roomName,
  campus,
  building,
  floor,
  roomType,
  departmentId,
  departmentName: departmentId ? departmentOf(departmentId)?.departmentName : null,
  capacity,
  status,
  statusReason,
  createdAt: minutesAgo(60 * 24 * 90),
  updatedAt: minutesAgo(60 * 30),
}))

export const openingTimes = []
let openingId = 501
for (const room of rooms) {
  for (let weekday = 1; weekday <= 7; weekday += 1) {
    openingTimes.push({
      id: openingId++,
      roomId: room.id,
      weekday,
      openTime: weekday >= 6 ? '08:00:00' : '07:00:00',
      closeTime: weekday >= 6 ? '21:00:00' : '22:00:00',
      isEnabled: true,
      createdAt: minutesAgo(60 * 24 * 30),
      updatedAt: minutesAgo(60 * 24 * 3),
    })
  }
}

export const seats = []
let seatId = 1001
for (const room of rooms) {
  const count = Math.min(room.capacity, 36)
  for (let index = 0; index < count; index += 1) {
    const disabled = room.status === 'DISABLED' || (room.id === 103 && [5, 17].includes(index))
    seats.push({
      id: seatId++,
      roomId: room.id,
      seatNo: String(index + 1).padStart(3, '0'),
      hasFixedSocket: index % 3 === 0,
      hasTrackSocket: index % 7 === 3,
      status: room.status === 'DISABLED' ? 'DISABLED' : disabled ? 'DISABLED' : 'NORMAL',
      statusReason: room.status === 'DISABLED' ? '所属空间停用' : disabled ? '插座线路检修' : null,
      createdAt: minutesAgo(60 * 24 * 60),
      updatedAt: minutesAgo(60 * 20),
    })
  }
}

export function roomSummary(room) {
  const list = seats.filter((seat) => seat.roomId === room.id)
  return {
    totalSeats: list.length,
    normalSeats: list.filter((seat) => seat.status === 'NORMAL').length,
    disabledSeats: list.filter((seat) => seat.status === 'DISABLED').length,
    retiredSeats: list.filter((seat) => seat.status === 'RETIRED').length,
  }
}

// ---------------- 通知 ----------------

const notificationSeeds = [
  [301, 'M1', 'RESERVATION', 'RES-20261211-001', 101, '预约成功', '图书馆三层自习室 A-021 座位预约成功，请提前 15 分钟到场签到。', 'SENT', 0, 45],
  [302, 'M1', 'RESERVATION', 'RES-20261211-002', 101, '预约提醒', '您预约的第一教学楼 A101 座位将在 15 分钟后开始，请及时签到。', 'SENT', 0, 120],
  [303, 'M1', 'RESERVATION', 'RES-20261210-008', 101, '签到超时取消', '预约已超时未签到，系统已自动取消并记录违约。', 'SENT', 0, 60 * 26],
  [304, 'M2', 'APPLICATION', 'APL-20261210-004', 202, '审批通过', '您提交的《算法课程研讨》教室申请已通过院系审批，等待教室确认。', 'SENT', 0, 60 * 8],
  [305, 'M2', 'APPLICATION', 'APL-20261209-002', 202, '申请驳回', '您的教室申请因时间冲突被驳回：该时段已有整教室占用。', 'FAILED', 0, 60 * 30],
  [306, 'M2', 'APPLICATION', 'APL-20261211-011', 101, '待审批提醒', '有一条新的教室申请待审批，请及时处理。', 'PENDING', 0, 8],
  [307, 'M3', 'REPAIR_ORDER', 'WO-20261211-003', 204, '新工单派发', '图书馆三层自习室报修工单已派发给您，请及时响应。', 'SENT', 0, 70],
  [308, 'M3', 'REPAIR_ORDER', 'WO-20261210-006', 204, '超时升级', '工单已超过维修时限，已升级至运营管理员。', 'FAILED', 1, 60 * 20],
  [309, 'M3', 'REPAIR_ORDER', 'WO-20261210-006', 105, '维修完成通知', '您报修的工单已完成维修并通过验收。', 'SENT', 0, 60 * 6],
  [310, 'M1', 'RESERVATION', 'RES-20261209-014', 201, '预约提醒', '您预约的图书馆四层静音自习室座位将在 15 分钟后开始。', 'SENT', 0, 60 * 40],
  [311, 'M3', 'REPAIR_ORDER', 'WO-20261211-004', 105, '新工单派发', '第二教学楼 B201 电源故障工单已派发。', 'FAILED', 0, 35],
  [312, 'M2', 'APPLICATION', 'APL-20261208-001', 202, '超时自动撤销', '申请超过审批时限，已被系统自动撤销。', 'SENT', 0, 60 * 50],
]

export const notifications = notificationSeeds.map(([id, sourceModule, businessType, businessId, receiverId, notificationType, content, status, retryCount, minutes]) => ({
  id,
  requestKey: `${sourceModule.toLowerCase()}-${businessId}`,
  sourceModule,
  businessType,
  businessId,
  roomId: null,
  departmentId: null,
  receiverId,
  notificationType,
  channel: 'EMAIL',
  content,
  status,
  errorMessage: status === 'FAILED' ? 'SMTP 连接超时，邮件未送达' : undefined,
  sentAt: status === 'SENT' ? minutesAgo(minutes) : undefined,
  retryCount,
  lastRetryAt: retryCount ? minutesAgo(minutes - 5) : undefined,
  lastRetryBy: retryCount ? 106 : undefined,
  createdAt: minutesAgo(minutes),
  updatedAt: minutesAgo(minutes - 2),
}))

// ---------------- 审计 ----------------

const auditSeeds = [
  [401, 'M1', 'RESERVATION', 'RES-20261211-001', 101, 'CREATE_RESERVATION', 'NORMAL', 'PENDING_CHECKIN', '创建自习座位预约', 'SUCCESS', 30],
  [402, 'M1', 'RESERVATION', 'RES-20261210-008', null, 'AUTO_CANCEL_NO_SHOW', 'PENDING_CHECKIN', 'NO_SHOW', '系统自动取消超时未签到预约', 'SUCCESS', 60 * 26],
  [403, 'M2', 'APPLICATION', 'APL-20261210-004', 202, 'APPROVE_LEVEL_1', 'PENDING_APPROVAL', 'RESOURCE_CONFIRMING', '院系审批员通过申请', 'SUCCESS', 60 * 7],
  [404, 'M2', 'APPLICATION', 'APL-20261209-002', 202, 'REJECT_APPLICATION', 'PENDING_APPROVAL', 'REJECTED', '时段冲突，驳回申请', 'SUCCESS', 60 * 29],
  [405, 'M3', 'REPAIR_ORDER', 'WO-20261211-003', 204, 'ASSIGN_WORKER', 'PENDING_ASSIGN', 'PENDING_REPAIR', '派单给维修人员孙立群', 'SUCCESS', 64],
  [406, 'M3', 'REPAIR_ORDER', 'WO-20261210-006', 204, 'SUBMIT_COMPLETION', 'REPAIRING', 'PENDING_ACCEPTANCE', '提交维修完工说明', 'SUCCESS', 60 * 8],
  [407, 'D', 'ROOM', '101', null, 'UPDATE_ROOM', 'NORMAL', 'DISABLED', '停用第一教学楼 A101 并进行照明检修', 'SUCCESS', 60 * 12],
  [408, 'D', 'USER', '203', null, 'ASSIGN_ROLE', null, null, '为郑晓岚追加教室管理员角色（院系范围）', 'SUCCESS', 60 * 20],
  [409, 'M2', 'APPLICATION', 'APL-20261211-011', 101, 'SUBMIT_APPLICATION', null, 'PENDING_APPROVAL', '提交教室使用申请', 'SUCCESS', 8],
  [410, 'D', 'NOTIFICATION', '307', null, 'RETRY_NOTIFICATION', 'FAILED', 'SENT', '手动重发失败通知', 'SUCCESS', 60 * 3],
  [411, 'D', 'USER', '999', null, 'DELETE_USER', null, null, '越权删除用户被拒绝', 'DENIED', 60 * 15],
  [412, 'M1', 'RESERVATION', 'RES-20261209-014', 201, 'CHECKIN', 'PENDING_CHECKIN', 'CHECKED_IN', '学生签到成功', 'SUCCESS', 60 * 39],
  [413, 'M3', 'REPAIR_ORDER', 'WO-20261211-004', 105, 'AUTO_ESCALATE', 'PENDING_REPAIR', 'PENDING_REPAIR', '维修超时，系统自动升级', 'SUCCESS', 20],
  [414, 'M2', 'APPLICATION', 'APL-20261208-001', 202, 'AUTO_CANCEL_TIMEOUT', 'PENDING_APPROVAL', 'EXPIRED', '审批超时自动撤销申请', 'SUCCESS', 60 * 49],
]

export const auditLogs = auditSeeds.map(([id, sourceModule, businessType, businessId, roomId, action, beforeStatus, afterStatus, detail, result, minutes]) => ({
  id,
  requestKey: `audit-${id}`,
  sourceModule,
  businessType,
  businessId,
  roomId,
  departmentId: null,
  operatorId: result === 'DENIED' ? 106 : 101,
  action,
  beforeStatus,
  afterStatus,
  detail,
  result,
  occurredAt: minutesAgo(minutes),
  createdAt: minutesAgo(minutes),
}))

export function paginate(list, query) {
  const page = Math.max(1, Number(query.page) || 1)
  const size = Math.max(1, Math.min(100, Number(query.size) || 10))
  const start = (page - 1) * size
  return { items: list.slice(start, start + size), page, size, total: list.length }
}

export { minutesAgo, minutesLater }
