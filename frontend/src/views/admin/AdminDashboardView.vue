<template>
  <div>
    <PageHeader eyebrow="运营工作台" title="运营工作台">
      <template #actions>
        <el-button v-if="canAudit" @click="router.push('/admin/audit-logs')">
          <AppIcon name="audit" />&nbsp;操作审计
        </el-button>
      </template>
    </PageHeader>

    <el-alert v-for="message in warnings" :key="message" :title="message" type="warning" :closable="false" />
    <div class="metrics-strip">
      <article v-if="canApprove" class="metric">
        <div class="metric-label"><AppIcon name="clipboard" size="sm" />待审批申请</div>
        <div class="metric-value">{{ m2.pending }} <small>条</small></div>
        <div class="metric-note">按审批链顺序处理</div>
      </article>
      <article v-if="canDispatch" class="metric">
        <div class="metric-label"><AppIcon name="wrench" size="sm" />维修处理中</div>
        <div class="metric-value">{{ m3.repairing }} <small>单</small></div>
        <div class="metric-note">{{ m3.pendingAssign }} 单待派发</div>
      </article>
      <article v-if="canDispatch" class="metric">
        <div class="metric-label"><AppIcon name="check" size="sm" />待验收</div>
        <div class="metric-value">{{ m3.pendingAcceptance }} <small>单</small></div>
        <div class="metric-note">验收通过后解除座位下架</div>
      </article>
      <article v-if="canDispatch" class="metric">
        <div class="metric-label"><AppIcon name="alert" size="sm" />超时工单</div>
        <div class="metric-value">{{ m3.overdue }} <small>单</small></div>
        <div class="metric-note">已触发超时升级规则</div>
      </article>
    </div>

    <div class="grid-2">
      <SurfaceCard v-if="canApprove" title="教室审批队列" icon="clipboard" flush>
        <template #extra>
          <button class="link-button" type="button" @click="router.push('/classrooms/approvals')">进入审批中心</button>
        </template>
        <el-table :data="pendingApplications.slice(0, 4)" style="width: 100%">
          <el-table-column prop="roomName" label="教室" min-width="150" />
          <el-table-column prop="organizationName" label="组织" min-width="100" />
          <el-table-column label="当前环节" width="120">
            <template #default="{ row }">{{ row.currentStepNo ? '第 ' + row.currentStepNo + ' 级' : row.steps?.[row.currentStep]?.roleName || '—' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
        </el-table>
      </SurfaceCard>

      <SurfaceCard v-if="canDispatch" title="维修调度队列" icon="wrench" flush>
        <template #extra>
          <button class="link-button" type="button" @click="router.push('/repairs/dispatch')">进入维修派单</button>
        </template>
        <el-table :data="openTickets.slice(0, 4)" style="width: 100%">
          <el-table-column prop="roomName" label="位置" min-width="150" />
          <el-table-column prop="faultType" label="故障" width="110" />
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <StatusTag :status="row.status" />
            </template>
          </el-table-column>
        </el-table>
      </SurfaceCard>
    </div>

    <SurfaceCard v-if="canAudit" title="最近操作审计" icon="audit" class="mt-20" flush>
      <template #extra>
        <button class="link-button" type="button" @click="router.push('/admin/audit-logs')">查看全部</button>
      </template>
      <el-table :data="auditLogs" style="width: 100%">
        <el-table-column prop="occurredAt" label="时间" width="170">
          <template #default="{ row }">{{ fmtDateTime(row.occurredAt) }}</template>
        </el-table-column>
        <el-table-column prop="sourceModule" label="模块" width="80" />
        <el-table-column prop="action" label="操作" min-width="160" />
        <el-table-column prop="detail" label="说明" min-width="240" show-overflow-tooltip />
        <el-table-column label="结果" width="90">
          <template #default="{ row }"><StatusTag :status="row.result" /></template>
        </el-table-column>
      </el-table>
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { listAuditLogs } from '@/api/d-notify-audit'
import { listAllApplications, statsOverview } from '@/modules/m2-classroom/service'
import { listAllTickets, ticketStats } from '@/modules/m3-repair/service'

const router = useRouter()
const auth = useAuthStore()
const allowed = path => auth.canAccess(router.resolve(path).meta.roles)
const canApprove = allowed('/classrooms/approvals')
const canDispatch = allowed('/repairs/dispatch')
const canAudit = allowed('/admin/audit-logs')
const warnings = ref([])
const applications = ref([])
const tickets = ref([])
const auditLogs = ref([])
const m2 = ref({ pending: '—' })
const m3 = ref({ repairing: '—', pendingAssign: '—', pendingAcceptance: '—', overdue: '—' })

const pendingApplications = computed(() => applications.value.filter((item) => item.status === 'PENDING_APPROVAL'))
const openTickets = computed(() => tickets.value.filter((item) => !['COMPLETED', 'CANCELLED'].includes(item.status)))

async function loadPanel(label, load) {
  try {
    await load()
  } catch (error) {
    const reason = error.response?.status === 403 ? '无访问权限' : '数据暂不可用'
    warnings.value.push(label + '：' + reason)
  }
}

onMounted(() => {
  if (canApprove) loadPanel('教室审批', async () => {
    applications.value = await listAllApplications()
    m2.value = statsOverview()
  })
  if (canDispatch) loadPanel('维修调度', async () => {
    tickets.value = await listAllTickets()
    m3.value = ticketStats()
  })
  if (canAudit) loadPanel('操作审计', async () => {
    const page = await listAuditLogs({ size: 6 })
    auditLogs.value = page.items || []
  })
})
</script>
