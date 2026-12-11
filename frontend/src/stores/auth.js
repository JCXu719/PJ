import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import * as rbacApi from '@/api/d-rbac'
import { DEMO_PASSWORD, ROLE_LIST, getRole } from '@/constants/roles'

const TOKEN_KEY = 'cr_access_token'
const USER_KEY = 'cr_user'

const isMock = import.meta.env.VITE_USE_MOCK !== 'false'

function demoUser(code) {
  const role = getRole(code)
  const index = ROLE_LIST.findIndex((item) => item.code === role.code)
  return {
    id: 101 + index,
    username: role.username,
    userNo: `2026${String(index + 1).padStart(4, '0')}`,
    realName: role.realName,
    phone: `1380000${String(101 + index).slice(-4)}`,
    email: `${role.username}@campus.edu.cn`,
    department: { departmentId: index + 1, departmentCode: 'DEMO', departmentName: role.department },
    roles: [{ roleCode: role.code, roleName: role.name, scopeType: 'GLOBAL', scopeRefId: null }],
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
  }
}

function readUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const storedUser = readUser()
  const token = ref(localStorage.getItem(TOKEN_KEY) || (isMock ? 'mock-token-student01' : ''))
  const user = ref(storedUser || (isMock ? demoUser('STUDENT') : null))

  if (isMock && (!storedUser || !localStorage.getItem(TOKEN_KEY))) {
    localStorage.setItem(TOKEN_KEY, token.value)
    localStorage.setItem(USER_KEY, JSON.stringify(user.value))
  }

  const isLoggedIn = computed(() => Boolean(token.value && user.value))
  const roleCode = computed(() => user.value?.roles?.[0]?.roleCode || '')
  const roleName = computed(() => user.value?.roles?.[0]?.roleName || '')
  const homePath = computed(() => getRole(roleCode.value).homePath)

  function persist(nextToken, nextUser) {
    token.value = nextToken
    user.value = nextUser
    if (nextToken) localStorage.setItem(TOKEN_KEY, nextToken)
    else localStorage.removeItem(TOKEN_KEY)
    if (nextUser) localStorage.setItem(USER_KEY, JSON.stringify(nextUser))
    else localStorage.removeItem(USER_KEY)
  }

  function canAccess(roles) {
    if (!roles || !roles.length) return true
    return roles.includes(roleCode.value)
  }

  async function login(username, password) {
    const data = await rbacApi.login({ username, password })
    persist(data.accessToken, data.user)
    return data.user
  }

  function switchRole(code) {
    const next = demoUser(code)
    persist(`mock-token-${next.username}`, next)
    return next
  }

  function updateUser(patch) {
    user.value = { ...user.value, ...patch }
    localStorage.setItem(USER_KEY, JSON.stringify(user.value))
  }

  async function refreshProfile() {
    const me = await rbacApi.getMe()
    updateUser(me)
    return me
  }

  async function logout() {
    try {
      if (isMock || token.value) await rbacApi.logout()
    } catch {
      // 退出失败不阻塞本地清理
    }
    persist('', null)
  }

  return {
    token,
    user,
    isMock,
    demoPassword: DEMO_PASSWORD,
    isLoggedIn,
    roleCode,
    roleName,
    homePath,
    canAccess,
    login,
    switchRole,
    updateUser,
    refreshProfile,
    logout,
  }
})
