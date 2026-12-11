import { mockRoute, mockError } from './index'
import {
  departments,
  paginate,
  roles,
  toPublicUser,
  userByToken,
  userByUsername,
  users,
} from './db'

const withUser = (ctx) => {
  const user = userByToken(ctx.headers.authorization)
  if (!user) throw mockError(401, 'UNAUTHORIZED', '登录凭证无效或已过期')
  return user
}

const loginPayload = (user) => ({
  accessToken: `mock-token-${user.username}`,
  tokenType: 'Bearer',
  expiresIn: 7200,
  user: toPublicUser(user),
})

mockRoute('post', '/auth/login', (ctx) => {
  const { username, password } = ctx.body
  const user = userByUsername(username)
  if (!user || user.password !== password) {
    throw mockError(401, 'INVALID_CREDENTIALS', '用户名或密码错误')
  }
  return loginPayload(user)
})

mockRoute('post', '/auth/logout', (ctx) => {
  withUser(ctx)
  return {}
})

mockRoute('get', '/auth/me', (ctx) => toPublicUser(withUser(ctx)))

mockRoute('get', '/auth/roles', () => ({ items: roles }))

mockRoute('get', '/departments', () => ({ items: departments }))

mockRoute('post', '/auth/register', (ctx) => {
  const { username, password, userNo, realName, phone, email, departmentId, userType } = ctx.body
  if (userByUsername(username)) {
    throw mockError(409, 'USERNAME_EXISTS', '用户名已存在')
  }
  if (!['STUDENT', 'TEACHER', 'MAINTENANCE_WORKER'].includes(userType)) {
    throw mockError(400, 'INVALID_USER_TYPE', '注册身份只能是学生、教师或维修人员')
  }
  if (userType !== 'MAINTENANCE_WORKER' && !departmentId) {
    throw mockError(400, 'DEPARTMENT_REQUIRED', '学生和教师必须选择所属院系')
  }
  const role = roles.find((item) => item.roleCode === userType)
  const now = new Date().toISOString()
  const user = {
    id: Math.max(...users.map((item) => item.id)) + 1,
    username,
    password,
    userNo,
    realName,
    phone,
    email,
    departmentId: departmentId || null,
    roles: [{ roleCode: role.roleCode, roleName: role.roleName, scopeType: 'GLOBAL', scopeRefId: null }],
    createdAt: now,
    updatedAt: now,
  }
  users.push(user)
  return { status: 201, data: loginPayload(user) }
})

mockRoute('get', '/users', (ctx) => {
  withUser(ctx)
  const { keyword = '', roleCode = '', page, size } = ctx.query
  const filtered = users
    .filter((user) => {
      if (roleCode && !user.roles.some((role) => role.roleCode === roleCode)) return false
      if (!keyword) return true
      const text = `${user.username} ${user.realName} ${user.userNo}`.toLowerCase()
      return text.includes(String(keyword).toLowerCase())
    })
    .sort((a, b) => a.id - b.id)
    .map(toPublicUser)
  return paginate(filtered, { page, size })
})

mockRoute('get', '/users/{userId}', (ctx) => {
  withUser(ctx)
  const user = users.find((item) => String(item.id) === ctx.params.userId)
  if (!user) throw mockError(404, 'USER_NOT_FOUND', '用户不存在')
  return toPublicUser(user)
})

mockRoute('put', '/users/{userId}', (ctx) => {
  withUser(ctx)
  const user = users.find((item) => String(item.id) === ctx.params.userId)
  if (!user) throw mockError(404, 'USER_NOT_FOUND', '用户不存在')
  Object.assign(user, {
    realName: ctx.body.realName ?? user.realName,
    phone: ctx.body.phone ?? user.phone,
    email: ctx.body.email ?? user.email,
    departmentId: ctx.body.departmentId ?? user.departmentId,
    updatedAt: new Date().toISOString(),
  })
  return toPublicUser(user)
})

mockRoute('delete', '/users/{userId}', (ctx) => {
  const current = withUser(ctx)
  const index = users.findIndex((item) => String(item.id) === ctx.params.userId)
  if (index < 0) throw mockError(404, 'USER_NOT_FOUND', '用户不存在')
  if (users[index].id === current.id) {
    throw mockError(409, 'SELF_DELETE_FORBIDDEN', '不允许删除当前登录账号')
  }
  users.splice(index, 1)
  return {}
})

mockRoute('put', '/users/{userId}/password', (ctx) => {
  withUser(ctx)
  const user = users.find((item) => String(item.id) === ctx.params.userId)
  if (!user) throw mockError(404, 'USER_NOT_FOUND', '用户不存在')
  if (!ctx.body.newPassword || ctx.body.newPassword.length < 8) {
    throw mockError(400, 'WEAK_PASSWORD', '新密码长度至少 8 位')
  }
  user.password = ctx.body.newPassword
  user.updatedAt = new Date().toISOString()
  return {}
})

mockRoute('get', '/users/{userId}/roles', (ctx) => {
  withUser(ctx)
  const user = users.find((item) => String(item.id) === ctx.params.userId)
  if (!user) throw mockError(404, 'USER_NOT_FOUND', '用户不存在')
  return { userId: user.id, roles: user.roles }
})

mockRoute('put', '/users/{userId}/roles', (ctx) => {
  const current = withUser(ctx)
  if (!current.roles.some((role) => role.roleCode === 'SUPER_ADMIN')) {
    throw mockError(403, 'FORBIDDEN', '仅超级管理员可分配角色')
  }
  const user = users.find((item) => String(item.id) === ctx.params.userId)
  if (!user) throw mockError(404, 'USER_NOT_FOUND', '用户不存在')
  const requested = Array.isArray(ctx.body.roles)
    ? ctx.body.roles
    : (Array.isArray(ctx.body.roleCodes) ? ctx.body.roleCodes.map((code) => ({ roleCode: code })) : [])
  if (!requested.length) throw mockError(400, 'ROLE_REQUIRED', '至少保留一个角色')
  user.roles = requested.map((item) => {
    const role = roles.find((entry) => entry.roleCode === item.roleCode)
    if (!role) throw mockError(400, 'ROLE_NOT_FOUND', `角色不存在：${item.roleCode}`)
    const scopeType = item.scopeType || 'GLOBAL'
    return {
      roleCode: role.roleCode,
      roleName: role.roleName,
      scopeType,
      scopeRefId: item.scopeRefId ?? null,
    }
  })
  user.updatedAt = new Date().toISOString()
  return toPublicUser(user)
})
