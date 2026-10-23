import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: MainLayout,
      children: [
        {
          path: '',
          redirect: '/student'
        },
        {
          path: 'student',
          name: 'student-home',
          component: () => import('../views/student/StudentHomeView.vue')
        },
        {
          path: 'teacher',
          name: 'teacher-home',
          component: () => import('../views/teacher/TeacherHomeView.vue')
        },
        {
          path: 'admin',
          name: 'admin-dashboard',
          component: () => import('../views/admin/AdminDashboardView.vue')
        }
      ]
    }
  ]
})

export default router
