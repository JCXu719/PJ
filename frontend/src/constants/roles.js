export const ROLES = {
  STUDENT: {
    code: 'STUDENT',
    name: '学生',
    username: 'student01',
    realName: '林知夏',
    department: '计算机学院',
    scope: '预约与服务权限',
    homePath: '/home/student',
  },
  TEACHER: {
    code: 'TEACHER',
    name: '教师',
    username: 'teacher01',
    realName: '陈启明',
    department: '软件工程系',
    scope: '申请人 · 教学空间权限',
    homePath: '/home/teacher',
  },
  DEPARTMENT_APPROVER: {
    code: 'DEPARTMENT_APPROVER',
    name: '院系审批员',
    username: 'approver01',
    realName: '周雅琴',
    department: '计算机学院',
    scope: '院系教室申请审批',
    homePath: '/home/admin',
  },
  CLASSROOM_ADMIN: {
    code: 'CLASSROOM_ADMIN',
    name: '教室管理员',
    username: 'classroom01',
    realName: '何建国',
    department: '教学楼管理科',
    scope: '本院系教室与预约管理',
    homePath: '/home/admin',
  },
  OPERATION_ADMIN: {
    code: 'OPERATION_ADMIN',
    name: '运营管理员',
    username: 'ops01',
    realName: '赵明远',
    department: '后勤保障部',
    scope: '审批、调度与审计权限',
    homePath: '/home/admin',
  },
  MAINTENANCE_WORKER: {
    code: 'MAINTENANCE_WORKER',
    name: '维修人员',
    username: 'worker01',
    realName: '孙立群',
    department: '物业维修中心',
    scope: '工单处理与维修进度',
    homePath: '/home/worker',
  },
  SUPER_ADMIN: {
    code: 'SUPER_ADMIN',
    name: '超级管理员',
    username: 'admin01',
    realName: '钱文博',
    department: '信息化办公室',
    scope: '系统管理与全局权限',
    homePath: '/home/admin',
  },
}

export const ROLE_LIST = Object.values(ROLES)

export const ROLE_NAME = Object.fromEntries(ROLE_LIST.map((r) => [r.code, r.name]))

export const DEMO_PASSWORD = 'Demo@123'

export function getRole(code) {
  return ROLES[code] || ROLES.STUDENT
}
