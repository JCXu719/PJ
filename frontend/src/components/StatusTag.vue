<template>
  <span class="status" :class="`status-${meta.tone}`">{{ label || meta.label }}</span>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  status: { type: String, default: '' },
  label: { type: String, default: '' },
})

const MAP = {
  // 资源
  NORMAL: { label: '正常', tone: 'green' },
  DISABLED: { label: '已停用', tone: 'amber' },
  RETIRED: { label: '已注销', tone: 'gray' },
  // 预约
  PENDING_CHECKIN: { label: '待签到', tone: 'amber' },
  CHECKED_IN: { label: '已签到', tone: 'green' },
  NO_SHOW: { label: '已违约', tone: 'red' },
  CANCELLED: { label: '已取消', tone: 'gray' },
  COMPLETED: { label: '已完成', tone: 'gray' },
  // 教室申请
  PENDING_APPROVAL: { label: '审批中', tone: 'amber' },
  RESOURCE_CONFIRMING: { label: '资源确认中', tone: 'blue' },
  APPROVED: { label: '已批准', tone: 'green' },
  REJECTED: { label: '已驳回', tone: 'red' },
  EXPIRED: { label: '已超时', tone: 'red' },
  // 审批环节
  WAITING: { label: '未开始', tone: 'gray' },
  PENDING: { label: '待审批', tone: 'amber' },
  SKIPPED: { label: '已跳过', tone: 'gray' },
  // 维修工单
  PENDING_ASSIGN: { label: '待派单', tone: 'amber' },
  PENDING_REPAIR: { label: '待维修', tone: 'blue' },
  REPAIRING: { label: '维修中', tone: 'amber' },
  PENDING_ACCEPTANCE: { label: '待验收', tone: 'blue' },
  // 通知
  SENT: { label: '已发送', tone: 'green' },
  FAILED: { label: '发送失败', tone: 'red' },
  // 审计
  SUCCESS: { label: '成功', tone: 'green' },
  FAILURE: { label: '失败', tone: 'red' },
  DENIED: { label: '拒绝', tone: 'red' },
}

const meta = computed(() => MAP[props.status] || { label: props.status || '未知', tone: 'gray' })
</script>
