<template>
  <div>
    <PageHeader eyebrow="M3 · 物业报修" title="完工验收">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>待验收</span>
        <strong>{{ pending.length }}</strong>
        <small>维修人员已提交完工</small>
      </div>
      <div class="metric">
        <span>已完成</span>
        <strong>{{ completed.length }}</strong>
        <small>验收通过</small>
      </div>
      <div class="metric">
        <span>已评价</span>
        <strong>{{ completed.filter((item) => item.evaluation).length }}</strong>
        <small>报修人已评分</small>
      </div>
      <div class="metric">
        <span>平均评分</span>
        <strong>{{ averageScore }}</strong>
        <small>仅统计已评价工单</small>
      </div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane :label="`待验收（${pending.length}）`" name="pending">
        <SurfaceCard title="待验收工单" icon="check" flush>
          <el-table v-loading="loading" :data="pending" style="width: 100%">
            <el-table-column label="工单 / 空间" min-width="210">
              <template #default="{ row }">
                <strong>{{ row.code }}</strong>
                <p class="text-xs faint mt-8">{{ row.roomName }}<template v-if="row.seatNo"> · 座位 {{ row.seatNo }}</template></p>
              </template>
            </el-table-column>
            <el-table-column label="故障 / 维修人员" min-width="200">
              <template #default="{ row }">
                {{ row.faultType }}
                <p class="text-xs faint mt-8">{{ row.workerName }}</p>
              </template>
            </el-table-column>
            <el-table-column prop="description" label="故障描述" min-width="200" show-overflow-tooltip />
            <el-table-column label="完工时间" width="155">
              <template #default="{ row }">{{ fmtDateTime(row.completedAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="230" fixed="right">
              <template #default="{ row }">
                <div class="inline-actions">
                  <el-button size="small" @click="openDetail(row)">详情</el-button>
                  <el-button size="small" type="danger" plain @click="reject(row)">不通过</el-button>
                  <el-button size="small" type="primary" @click="accept(row)">验收通过</el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>
          <EmptyState v-if="!loading && !pending.length" title="暂无待验收工单" />
        </SurfaceCard>
      </el-tab-pane>

      <el-tab-pane :label="`已完成（${completed.length}）`" name="completed">
        <SurfaceCard title="已完成工单" icon="clipboard" flush>
          <el-table :data="completed" style="width: 100%">
            <el-table-column prop="code" label="工单编号" width="170" />
            <el-table-column prop="roomName" label="空间" min-width="170" />
            <el-table-column prop="faultType" label="故障类型" width="120" />
            <el-table-column prop="workerName" label="维修人员" width="110" />
            <el-table-column label="验收时间" width="155">
              <template #default="{ row }">{{ fmtDateTime(row.acceptanceAt) }}</template>
            </el-table-column>
            <el-table-column label="评价" width="150">
              <template #default="{ row }">
                <el-rate v-if="row.evaluation" :model-value="row.evaluation.score" disabled size="small" />
                <span v-else class="text-xs faint">未评价</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90">
              <template #default="{ row }">
                <el-button size="small" @click="openDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>
        </SurfaceCard>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="detailVisible" title="工单详情" size="500px">
      <template v-if="current">
        <dl class="detail-grid">
          <div><dt>工单编号</dt><dd>{{ current.code }}</dd></div>
          <div><dt>状态</dt><dd><StatusTag :status="current.status" /></dd></div>
          <div><dt>空间</dt><dd>{{ current.roomName }}</dd></div>
          <div><dt>报修人</dt><dd>{{ current.reporterName }}</dd></div>
          <div><dt>维修人员</dt><dd>{{ current.workerName }}</dd></div>
          <div><dt>故障类型</dt><dd>{{ current.faultType }}</dd></div>
        </dl>
        <h4 class="block-title">故障描述</h4>
        <p class="text-sm muted">{{ current.description }}</p>
        <h4 class="block-title">处理轨迹</h4>
        <el-timeline>
          <el-timeline-item v-for="(event, index) in current.timeline" :key="index" :timestamp="fmtDateTime(event.time)" placement="top">
            <strong class="text-sm">{{ event.action }}</strong>
            <span class="text-xs faint"> · {{ event.actor }}</span>
            <p class="text-xs muted">{{ event.note }}</p>
          </el-timeline-item>
        </el-timeline>
        <RepairAttachmentLinks :ticket="current" />
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getTicket } from '../service'
import RepairAttachmentLinks from '../RepairAttachmentLinks.vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { acceptTicket, listAcceptanceTickets } from '../service'

const auth = useAuthStore()
const tickets = ref([])
const loading = ref(false)
const tab = ref('pending')
const detailVisible = ref(false)
const current = ref(null)

const pending = computed(() => tickets.value.filter((item) => item.status === 'PENDING_ACCEPTANCE'))
const completed = computed(() => tickets.value.filter((item) => item.status === 'COMPLETED'))
const averageScore = computed(() => {
  const scored = completed.value.filter((item) => item.evaluation)
  if (!scored.length) return '—'
  return (scored.reduce((sum, item) => sum + item.evaluation.score, 0) / scored.length).toFixed(1)
})

async function load() {
  loading.value = true
  try {
    tickets.value = await listAcceptanceTickets()
  } finally {
    loading.value = false
  }
}

async function openDetail(row) {
  try {
    current.value = await getTicket(row)
    detailVisible.value = true
  } catch (error) {
    ElMessage.error(error.message)
  }
}

async function accept(row) {
  try {
    const { value } = await ElMessageBox.prompt('验收意见（可留空）', `验收通过 ${row.code}`, {
      confirmButtonText: '确认通过',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：现场确认故障已排除',
    })
    await acceptTicket(row.id, true, value?.trim(), auth.user.realName)
    ElMessage.success('验收通过，工单完结，空间恢复可用')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '验收失败')
  }
}

async function reject(row) {
  try {
    const { value } = await ElMessageBox.prompt('请填写返修原因，工单将退回维修中。', `验收不通过 ${row.code}`, {
      confirmButtonText: '确认退回',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：灯管仍有一根闪烁，请复查线路',
      inputValidator: (value) => (value && value.trim().length >= 4) || '返修原因至少 4 个字',
    })
    await acceptTicket(row.id, false, value.trim(), auth.user.realName)
    ElMessage.success('已退回维修，维修人员将收到通知')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '操作失败')
  }
}

onMounted(load)
</script>

<style scoped>
.block-title {
  margin: 22px 0 10px;
  font-size: 13px;
}
</style>
