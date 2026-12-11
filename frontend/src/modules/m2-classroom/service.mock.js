import { todayAt } from '@/utils/date'

// 演示数据层：M2 接口契约尚未建立，页面通过本文件访问数据。
// 契约确认后替换为真实 api 调用即可。

const delay = (ms = 160) => new Promise((resolve) => setTimeout(resolve, ms))
const clone = (value) => JSON.parse(JSON.stringify(value))

let seq = 20
const nextCode = () => `APL-${todayAt(0).replaceAll('-', '')}-${String(seq++).padStart(3, '0')}`

const OPEN = ['PENDING_APPROVAL', 'RESOURCE_CONFIRMING', 'APPROVED']

const rules = [
  {
    id: 1,
    name: '计算机学院教室预约审批',
    departmentName: '计算机学院',
    scope: '计算机学院所属教室',
    approverRoleCodes: ['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN'],
    deadlineHours: 24,
    enabled: true,
  },
  {
    id: 2,
    name: '软件工程系教室预约审批',
    departmentName: '软件工程系',
    scope: '软件工程系所属教室',
    approverRoleCodes: ['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN'],
    deadlineHours: 24,
    enabled: true,
  },
  {
    id: 3,
    name: '校级公共教室预约审批',
    departmentName: '全校',
    scope: '公共教学楼教室',
    approverRoleCodes: ['OPERATION_ADMIN'],
    deadlineHours: 12,
    enabled: true,
  },
]

const roleNameOf = (code) =>
  ({ DEPARTMENT_APPROVER: '院系审批员', CLASSROOM_ADMIN: '教室管理员', OPERATION_ADMIN: '运营管理员' })[code] || code

const buildSteps = (roleCodes) =>
  roleCodes.map((code, index) => ({
    level: index + 1,
    roleCode: code,
    roleName: roleNameOf(code),
    status: index === 0 ? 'PENDING' : 'WAITING',
    handledBy: null,
    handledAt: null,
    comment: null,
  }))

const applications = [
  {
    id: 1,
    code: 'APL-20261211-011',
    applicantId: 102,
    applicantName: '陈启明',
    departmentName: '软件工程系',
    roomId: 102,
    roomName: '第一教学楼 A203',
    date: todayAt(2),
    start: '14:00',
    end: '16:00',
    headcount: 45,
    purpose: '算法设计与分析课程研讨',
    organization: '软件工程系',
    status: 'PENDING_APPROVAL',
    currentStep: 0,
    steps: buildSteps(['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN']),
    createdAt: new Date(Date.now() - 40 * 60000).toISOString(),
    deadline: new Date(Date.now() + 23 * 3600000).toISOString(),
  },
  {
    id: 2,
    code: 'APL-20261211-009',
    applicantId: 202,
    applicantName: '李思远',
    departmentName: '软件工程系',
    roomId: 106,
    roomName: '第一教学楼 A305 研讨室',
    date: todayAt(1),
    start: '09:00',
    end: '11:00',
    headcount: 20,
    purpose: '毕业设计小组集中辅导',
    organization: '软件工程系',
    status: 'PENDING_APPROVAL',
    currentStep: 1,
    steps: [
      { level: 1, roleCode: 'DEPARTMENT_APPROVER', roleName: '院系审批员', status: 'APPROVED', handledBy: '周雅琴', handledAt: new Date(Date.now() - 3 * 3600000).toISOString(), comment: '用途合理，同意。' },
      { level: 2, roleCode: 'CLASSROOM_ADMIN', roleName: '教室管理员', status: 'PENDING', handledBy: null, handledAt: null, comment: null },
    ],
    createdAt: new Date(Date.now() - 5 * 3600000).toISOString(),
    deadline: new Date(Date.now() + 19 * 3600000).toISOString(),
  },
  {
    id: 3,
    code: 'APL-20261210-004',
    applicantId: 102,
    applicantName: '陈启明',
    departmentName: '软件工程系',
    roomId: 107,
    roomName: '第一教学楼 A102',
    date: todayAt(1),
    start: '10:00',
    end: '12:00',
    headcount: 38,
    purpose: '软件过程管理课程补课',
    organization: '软件工程系',
    status: 'APPROVED',
    currentStep: 2,
    steps: [
      { level: 1, roleCode: 'DEPARTMENT_APPROVER', roleName: '院系审批员', status: 'APPROVED', handledBy: '周雅琴', handledAt: new Date(Date.now() - 26 * 3600000).toISOString(), comment: '同意。' },
      { level: 2, roleCode: 'CLASSROOM_ADMIN', roleName: '教室管理员', status: 'APPROVED', handledBy: '何建国', handledAt: new Date(Date.now() - 25 * 3600000).toISOString(), comment: '教室时段空闲，已确认占用。' },
    ],
    createdAt: new Date(Date.now() - 28 * 3600000).toISOString(),
    deadline: new Date(Date.now() - 4 * 3600000).toISOString(),
  },
  {
    id: 4,
    code: 'APL-20261209-002',
    applicantId: 202,
    applicantName: '李思远',
    departmentName: '软件工程系',
    roomId: 102,
    roomName: '第一教学楼 A203',
    date: todayAt(0),
    start: '16:00',
    end: '18:00',
    headcount: 50,
    purpose: '项目答辩彩排',
    organization: '软件工程系',
    status: 'REJECTED',
    currentStep: 0,
    steps: [
      { level: 1, roleCode: 'DEPARTMENT_APPROVER', roleName: '院系审批员', status: 'REJECTED', handledBy: '周雅琴', handledAt: new Date(Date.now() - 29 * 3600000).toISOString(), comment: '该时段已有整教室占用，请调整时间。' },
      { level: 2, roleCode: 'CLASSROOM_ADMIN', roleName: '教室管理员', status: 'SKIPPED', handledBy: null, handledAt: null, comment: null },
    ],
    createdAt: new Date(Date.now() - 30 * 3600000).toISOString(),
    deadline: new Date(Date.now() - 6 * 3600000).toISOString(),
  },
  {
    id: 5,
    code: 'APL-20261208-001',
    applicantId: 202,
    applicantName: '李思远',
    departmentName: '软件工程系',
    roomId: 101,
    roomName: '第一教学楼 A101',
    date: todayAt(-1),
    start: '14:00',
    end: '16:00',
    headcount: 40,
    purpose: '学术讲座',
    organization: '软件工程系',
    status: 'EXPIRED',
    currentStep: 1,
    steps: [
      { level: 1, roleCode: 'DEPARTMENT_APPROVER', roleName: '院系审批员', status: 'APPROVED', handledBy: '周雅琴', handledAt: new Date(Date.now() - 49 * 3600000).toISOString(), comment: '同意。' },
      { level: 2, roleCode: 'CLASSROOM_ADMIN', roleName: '教室管理员', status: 'PENDING', handledBy: null, handledAt: null, comment: null },
    ],
    createdAt: new Date(Date.now() - 50 * 3600000).toISOString(),
    deadline: new Date(Date.now() - 26 * 3600000).toISOString(),
  },
  {
    id: 6,
    code: 'APL-20261208-006',
    applicantId: 102,
    applicantName: '陈启明',
    departmentName: '软件工程系',
    roomId: 107,
    roomName: '第一教学楼 A102',
    date: todayAt(0),
    start: '19:00',
    end: '21:00',
    headcount: 30,
    purpose: '学生答疑',
    organization: '软件工程系',
    status: 'CANCELLED',
    currentStep: 0,
    steps: buildSteps(['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN']),
    cancelReason: '排课调整，主动撤销',
    createdAt: new Date(Date.now() - 52 * 3600000).toISOString(),
    deadline: new Date(Date.now() - 28 * 3600000).toISOString(),
  },
]

function resolveRule(departmentName) {
  return rules.find((rule) => rule.enabled && rule.departmentName === departmentName) || rules.find((rule) => rule.enabled && rule.departmentName === '全校')
}

export async function refreshFlowPreview() {}

export function flowPreview(departmentName) {
  const rule = resolveRule(departmentName) || rules[0]
  return {
    ruleName: rule.name,
    deadlineHours: rule.deadlineHours,
    steps: rule.approverRoleCodes.map((code) => roleNameOf(code)),
  }
}

export async function listMyApplications(applicantId = 102) {
  await delay()
  return clone(applications.filter((item) => item.applicantId === applicantId).sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt)))
}

export async function listAllApplications() {
  await delay()
  return clone([...applications].sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt)))
}

export async function listPendingForRole(roleCode) {
  await delay()
  return clone(
    applications
      .filter((item) => item.status === 'PENDING_APPROVAL')
      .filter((item) => item.steps[item.currentStep]?.roleCode === roleCode)
      .sort((a, b) => new Date(a.deadline) - new Date(b.deadline)),
  )
}

export async function approveApplication(applicationId, comment, actorName) {
  await delay()
  const application = applications.find((item) => item.id === applicationId)
  if (!application) throw new Error('申请不存在')
  if (application.status !== 'PENDING_APPROVAL') throw new Error('该申请当前不处于审批中')
  const step = application.steps[application.currentStep]
  step.status = 'APPROVED'
  step.handledBy = actorName || step.roleName
  step.handledAt = new Date().toISOString()
  step.comment = comment || '同意'
  const next = application.steps[application.currentStep + 1]
  if (next) {
    next.status = 'PENDING'
    application.currentStep += 1
  } else {
    application.status = 'APPROVED'
    application.currentStep = application.steps.length
  }
  return clone(application)
}

export async function rejectApplication(applicationId, reason, actorName) {
  await delay()
  const application = applications.find((item) => item.id === applicationId)
  if (!application) throw new Error('申请不存在')
  if (application.status !== 'PENDING_APPROVAL') throw new Error('该申请当前不处于审批中')
  if (!reason) throw new Error('驳回理由不能为空')
  const step = application.steps[application.currentStep]
  step.status = 'REJECTED'
  step.handledBy = actorName || step.roleName
  step.handledAt = new Date().toISOString()
  step.comment = reason
  application.steps.slice(application.currentStep + 1).forEach((item) => {
    item.status = 'SKIPPED'
  })
  application.status = 'REJECTED'
  return clone(application)
}

export async function cancelApplication(applicationId, reason) {
  await delay()
  const application = applications.find((item) => item.id === applicationId)
  if (!application) throw new Error('申请不存在')
  if (!OPEN.includes(application.status)) throw new Error('该阶段不允许撤销申请')
  application.status = 'CANCELLED'
  application.cancelReason = reason || '申请人主动撤销'
  application.steps[application.currentStep] && (application.steps[application.currentStep].status = 'SKIPPED')
  return clone(application)
}

export async function createApplication(payload) {
  await delay()
  const { applicantId, applicantName, departmentName, roomId, roomName, date, start, end, headcount, purpose, organization } = payload
  if (!roomId || !date || !start || !end || !purpose) throw new Error('请完整填写申请信息')
  if (end <= start) throw new Error('结束时间必须晚于开始时间')
  if (headcount > payload.capacity) throw new Error(`人数不能超过教室容量（${payload.capacity} 人）`)
  const rule = resolveRule(departmentName) || rules[0]
  const application = {
    id: Date.now(),
    code: nextCode(),
    applicantId,
    applicantName,
    departmentName,
    roomId,
    roomName,
    date,
    start,
    end,
    headcount,
    purpose,
    organization: organization || departmentName,
    status: 'PENDING_APPROVAL',
    currentStep: 0,
    steps: buildSteps(rule.approverRoleCodes),
    createdAt: new Date().toISOString(),
    deadline: new Date(Date.now() + rule.deadlineHours * 3600000).toISOString(),
  }
  applications.push(application)
  return clone(application)
}

export async function listRules() {
  await delay(100)
  return clone(rules)
}

export async function saveRule(rule) {
  await delay()
  const target = rules.find((item) => item.id === rule.id)
  if (target) Object.assign(target, rule)
  else rules.push({ ...rule, id: Date.now() })
  return clone(rules)
}

export async function toggleRule(ruleId, enabled) {
  await delay(100)
  const rule = rules.find((item) => item.id === ruleId)
  if (rule) rule.enabled = enabled
  return clone(rules)
}

export function statsOverview() {
  return {
    pending: applications.filter((item) => item.status === 'PENDING_APPROVAL').length,
    approved: applications.filter((item) => item.status === 'APPROVED').length,
    rejected: applications.filter((item) => item.status === 'REJECTED').length,
    expired: applications.filter((item) => item.status === 'EXPIRED').length,
  }
}

export { OPEN }
