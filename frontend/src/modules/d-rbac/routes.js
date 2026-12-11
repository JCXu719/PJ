export default [
  {
    path: '/profile',
    name: 'd-profile',
    component: () => import('./views/ProfileView.vue'),
    meta: { title: '个人信息', module: 'D-RBAC', navGroup: '个人中心', navLabel: '个人信息', icon: 'user', navOrder: 10, groupOrder: 5 },
  },
  {
    path: '/admin/users',
    name: 'd-users-admin',
    component: () => import('./views/UsersAdminView.vue'),
    meta: {
      title: '用户与角色管理',
      module: 'D-RBAC',
      navGroup: '系统管理',
      navLabel: '用户与角色',
      icon: 'users',
      navOrder: 10,
      groupOrder: 4,
      roles: ['SUPER_ADMIN'],
    },
  },
]
