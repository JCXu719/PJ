import { ref } from 'vue'
import { defineStore } from 'pinia'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem('access_token') || '')
  const role = ref(localStorage.getItem('role') || '')

  function clear() {
    token.value = ''
    role.value = ''
    localStorage.removeItem('access_token')
    localStorage.removeItem('role')
  }

  return { token, role, clear }
})
