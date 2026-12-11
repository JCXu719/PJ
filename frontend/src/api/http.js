import axios from 'axios'
import { installMock } from './mock'

const http = axios.create({
  baseURL: '/api/v1',
  timeout: 10000,
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('cr_access_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => response.data,
  (error) => {
    const payload = error.response?.data
    error.message = payload?.message || error.message || '请求失败'
    error.code = payload?.code
    error.fieldErrors = payload?.fieldErrors || []
    return Promise.reject(error)
  },
)

if (import.meta.env.VITE_USE_MOCK !== 'false') {
  installMock(http)
}

export default http
