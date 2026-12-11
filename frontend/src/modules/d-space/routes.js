export default [
  {
    path: '/admin/rooms',
    name: 'd-rooms-admin',
    component: () => import('./views/RoomAdminView.vue'),
    meta: {
      title: '自习室管理',
      module: 'D-Space',
      navGroup: '自习空间',
      navLabel: '自习室管理',
      icon: 'building',
      navOrder: 60,
      groupOrder: 1,
      roles: ['CLASSROOM_ADMIN', 'OPERATION_ADMIN', 'SUPER_ADMIN'],
    },
  },
  {
    path: '/admin/room-seats',
    name: 'd-seats-admin',
    component: () => import('./views/SeatAdminView.vue'),
    meta: {
      title: '座位主数据',
      module: 'D-Space',
      navGroup: '自习空间',
      navLabel: '座位管理',
      icon: 'grid',
      navOrder: 70,
      groupOrder: 1,
      roles: ['CLASSROOM_ADMIN', 'OPERATION_ADMIN', 'SUPER_ADMIN'],
    },
  },
]
