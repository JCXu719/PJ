export default [
  {
    path: '/classrooms/apply',
    name: 'm2-apply',
    component: import.meta.env.VITE_USE_MOCK === 'false'
      ? () => import('./views/SubmitView.vue')
      : () => import('./views/ApplyView.vue'),
    meta: { title: '教室使用申请', module: 'M2', navGroup: '教室预约', navLabel: '发起申请', icon: 'door', navOrder: 10, groupOrder: 2, roles: ['TEACHER'] },
  },
  {
    path: '/classrooms/my',
    name: 'm2-my-applications',
    component: import.meta.env.VITE_USE_MOCK === 'false' ? () => import('./views/QueryView.vue') : () => import('./views/MyApplicationsView.vue'),
    meta: { title: '我的教室申请', module: 'M2', navGroup: '教室预约', navLabel: '我的申请', icon: 'clipboard', navOrder: 20, groupOrder: 2, roles: ['TEACHER'] },
  },
  {
    path: '/classrooms/approvals',
    name: 'm2-approvals',
    component: import.meta.env.VITE_USE_MOCK === 'false' ? () => import('./views/QueryView.vue') : () => import('./views/ApprovalCenterView.vue'),
    meta: {
      title: '审批中心',
      module: 'M2',
      navGroup: '教室预约',
      navLabel: '审批中心',
      icon: 'check',
      navOrder: 30,
      groupOrder: 2,
      roles: ['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN'],
    },
  },
  {
    path: '/classrooms/rules',
    name: 'm2-rules',
    component: import.meta.env.VITE_USE_MOCK === 'false'
      ? () => import('./views/RuleManagementView.vue')
      : () => import('./views/ApprovalRulesView.vue'),
    meta: {
      title: '审批规则配置',
      module: 'M2',
      navGroup: '教室预约',
      navLabel: '审批规则',
      icon: 'sliders',
      navOrder: 40,
      groupOrder: 2,
      roles: ['OPERATION_ADMIN', 'SUPER_ADMIN'],
    },
  },
]
