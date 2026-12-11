import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '@/layouts/MainLayout.vue'
import { setupGuards } from './guards'
import { useAuthStore } from '@/stores/auth'

import m1Routes from '@/modules/m1-seat/routes'
import m2Routes from '@/modules/m2-classroom/routes'
import m3Routes from '@/modules/m3-repair/routes'
import rbacRoutes from '@/modules/d-rbac/routes'
import spaceRoutes from '@/modules/d-space/routes'
import notifyRoutes from '@/modules/d-notify-audit/routes'

const homeRoutes = [
  {
    path: '/home/student',
    name: 'home-student',
    component: () => import('@/views/student/StudentHomeView.vue'),
    meta: { title: '学生工作台', navGroup: '工作台', navLabel: '工作台', icon: 'grid', navOrder: 1, groupOrder: 0, roles: ['STUDENT'] },
  },
  {
    path: '/home/teacher',
    name: 'home-teacher',
    component: () => import('@/views/teacher/TeacherHomeView.vue'),
    meta: { title: '教师工作台', navGroup: '工作台', navLabel: '工作台', icon: 'grid', navOrder: 1, groupOrder: 0, roles: ['TEACHER'] },
  },
  {
    path: '/home/admin',
    name: 'home-admin',
    component: () => import('@/views/admin/AdminDashboardView.vue'),
    meta: {
      title: '运营工作台',
      navGroup: '工作台',
      navLabel: '工作台',
      icon: 'grid',
      navOrder: 1,
      groupOrder: 0,
      roles: ['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN', 'OPERATION_ADMIN', 'SUPER_ADMIN'],
    },
  },
  {
    path: '/home/worker',
    name: 'home-worker',
    component: () => import('@/views/worker/WorkerHomeView.vue'),
    meta: { title: '维修工作台', navGroup: '工作台', navLabel: '工作台', icon: 'grid', navOrder: 1, groupOrder: 0, roles: ['MAINTENANCE_WORKER'] },
  },
]

const routes = [
  { path: '/login', name: 'login', component: () => import('@/views/auth/LoginView.vue'), meta: { public: true, title: '登录' } },
  { path: '/register', name: 'register', component: () => import('@/views/auth/RegisterView.vue'), meta: { public: true, title: '注册' } },
  {
    path: '/',
    component: MainLayout,
    redirect: () => useAuthStore().homePath,
    children: [
      ...homeRoutes,
      ...m1Routes,
      ...m2Routes,
      ...m3Routes,
      ...rbacRoutes,
      ...spaceRoutes,
      ...notifyRoutes,
      {
        path: '/forbidden',
        name: 'forbidden',
        component: () => import('@/views/error/ForbiddenView.vue'),
        meta: { title: '无权访问' },
      },
      {
        path: '/:pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/views/error/NotFoundView.vue'),
        meta: { title: '页面不存在' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

setupGuards(router)

export default router
