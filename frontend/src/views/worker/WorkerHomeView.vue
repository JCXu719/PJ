<template>
  <div>
    <PageHeader eyebrow="维修工作台" title="今日维修任务">
      <template #actions>
        <el-button type="primary" @click="router.push('/repairs/queue')">
          <AppIcon name="wrench" />&nbsp;进入工单列表
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <article class="metric">
        <div class="metric-label"><AppIcon name="clipboard" size="sm" />待维修</div>
        <div class="metric-value">{{ pending }}</div>
        <div class="metric-note">已派单，等待到场</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="activity" size="sm" />维修中</div>
        <div class="metric-value">{{ repairing }}</div>
        <div class="metric-note">相关座位处于下架状态</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="check" size="sm" />待验收</div>
        <div class="metric-value">{{ acceptance }}</div>
        <div class="metric-note">已提交完工说明</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="alert" size="sm" />超时</div>
        <div class="metric-value">{{ overdueCount }}</div>
        <div class="metric-note">超过处理时限将自动升级</div>
      </article>
    </div>

    <SurfaceCard title="我的工单" icon="wrench" flush>
      <template #extra>
        <button class="link-button" type="button" @click="router.push('/repairs/queue')">查看全部</button>
      </template>
      <el-table :data="tickets" style="width: 100%">
        <el-table-column prop="code" label="工单号" width="170" />
        <el-table-column prop="roomName" label="位置" min-width="180" />
        <el-table-column prop="faultType" label="故障类型" width="120" />
        <el-table-column label="处理时限" width="170">
          <template #default="{ row }">
            <span :class="{ 'is-overdue': isOverdue(row) }">{{ fmtDateTime(row.deadline) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
      </el-table>
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { listWorkerTickets } from '@/modules/m3-repair/service'

const router = useRouter()
const auth = useAuthStore()
const tickets = ref([])

const pending = computed(() => tickets.value.filter((item) => item.status === 'PENDING_REPAIR').length)
const repairing = computed(() => tickets.value.filter((item) => item.status === 'REPAIRING').length)
const acceptance = computed(() => tickets.value.filter((item) => item.status === 'PENDING_ACCEPTANCE').length)
const overdueCount = computed(() => tickets.value.filter((item) => isOverdue(item)).length)

function isOverdue(ticket) {
  return ['PENDING_REPAIR', 'REPAIRING'].includes(ticket.status) && new Date(ticket.deadline) < new Date()
}

onMounted(async () => {
  tickets.value = (await listWorkerTickets(auth.user.realName)).filter((item) => !['COMPLETED', 'CANCELLED'].includes(item.status))
})
</script>

<style scoped>
.is-overdue {
  color: var(--danger);
  font-weight: 600;
}
</style>
