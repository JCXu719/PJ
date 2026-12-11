import { useAuthStore } from '@/stores/auth'

export function setupGuards(router) {
  router.beforeEach((to) => {
    document.title = to.meta.title ? `${to.meta.title} · 校园资源服务平台` : '校园资源服务平台'
    if (to.meta.public) return true

    const auth = useAuthStore()
    if (!auth.isLoggedIn) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    if (!auth.canAccess(to.meta.roles)) {
      return { name: 'forbidden', query: { from: to.fullPath } }
    }
    return true
  })
}
