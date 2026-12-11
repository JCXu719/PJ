export default [
  {
    path: '/notifications',
    name: 'd-my-notifications',
    component: () => import('./views/MyNotificationsView.vue'),
    meta: { title: '我的通知', module: 'D-Notify', navGroup: '个人中心', navLabel: '我的通知', icon: 'bell', navOrder: 20, groupOrder: 5 },
  },
  {
    path: '/admin/notifications',
    name: 'd-notifications-admin',
    component: () => import('./views/NotificationAdminView.vue'),
    meta: {
      title: '通知记录',
      module: 'D-Notify',
      navGroup: '系统管理',
      navLabel: '通知记录',
      icon: 'bell',
      navOrder: 20,
      groupOrder: 4,
      roles: ['OPERATION_ADMIN', 'SUPER_ADMIN'],
    },
  },
  {
    path: '/admin/audit-logs',
    name: 'd-audit-logs',
    component: () => import('./views/AuditLogView.vue'),
    meta: {
      title: '操作审计',
      module: 'D-Audit',
      navGroup: '系统管理',
      navLabel: '操作审计',
      icon: 'audit',
      navOrder: 30,
      groupOrder: 4,
      roles: ['OPERATION_ADMIN', 'SUPER_ADMIN'],
    },
  },
]
