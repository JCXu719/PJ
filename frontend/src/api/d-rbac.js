import http from './http'

export function register(payload) {
  return http.post('/auth/register', payload)
}

export function login(payload) {
  return http.post('/auth/login', payload)
}

export function logout() {
  return http.post('/auth/logout')
}

export function getMe() {
  return http.get('/auth/me')
}

export function listRoles() {
  return http.get('/auth/roles')
}

export function listDepartments() {
  return http.get('/departments')
}

export function listUsers(params = {}) {
  return http.get('/users', { params })
}

export function getUser(userId) {
  return http.get(`/users/${userId}`)
}

export function updateUser(userId, payload) {
  return http.put(`/users/${userId}`, payload)
}

export function deleteUser(userId) {
  return http.delete(`/users/${userId}`)
}

export function changePassword(userId, payload) {
  return http.put(`/users/${userId}/password`, payload)
}

export function getUserRoles(userId) {
  return http.get(`/users/${userId}/roles`)
}

export function assignRoles(userId, roles) {
  return http.put(`/users/${userId}/roles`, { roles })
}
