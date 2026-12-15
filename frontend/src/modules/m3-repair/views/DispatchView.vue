<template>
  <div>
    <PageHeader eyebrow="M3 · 物业报修" title="维修派单">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>待派单</span>
        <strong>{{ tickets.filter((item) => item.status === 'PENDING_ASSIGN').length }}</strong>
        <small>需要立即分配</small>
      </div>
      <div class="metric">
        <span>处理中</span>
        <strong>{{ tickets.filter((item) => ['PENDING_REPAIR', 'REPAIRING'].includes(item.status)).length }}</strong>
        <small>待维修与维修中</small>
      </div>
      <div class="metric">
        <span>已超时</span>
        <strong>{{ overdueCount }}</strong>
        <small>已升级至运营管理员</small>
      </div>
      <div class="metric">
        <span>维修人员</span>
        <strong>{{ workers.length }}</strong>
        <small>可派单资源</small>
      </div>
    </div>

    <SurfaceCard title="工单队列" icon="clipboard" flush>
      <div class="filter-bar surface-body">
        <el-radio-group v-model="scope">
          <el-radio-button value="open">待处理</el-radio-button>
          <el-radio-button value="all">全部工单</el-radio-button>
        </el-radio-group>
        <div class="filter-bar-spacer" />
        <span class="text-xs faint">{{ filtered.length }} 条工单</span>
      </div>

      <el-table v-loading="loading" :data="filtered" style="width: 100%">
        <el-table-column label="工单 / 报修人" min-width="190">
          <template #default="{ row }">
            <strong>{{ row.code }}</strong>
            <p class="text-xs faint mt-8">{{ row.reporterName }} · {{ fmtDateTime(row.createdAt) }}</p>
          </template>
        </el-table-column>
        <el-table-column label="空间 / 位置" min-width="200">
          <template #default="{ row }">
            {{ row.roomName }}
            <p class="text-xs faint mt-8">{{ row.location }}</p>
          </template>
        </el-table-column>
        <el-table-column label="故障" min-width="160">
          <template #default="{ row }">
            {{ row.faultType }}
            <p class="text-xs faint mt-8">{{ row.description }}</p>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <StatusTag :status="row.status" />
            <p v-if="isOverdue(row)" class="text-xs mt-8 overdue">已超时</p>
          </template>
        </el-table-column>
        <el-table-column label="维修人员" width="110">
          <template #default="{ row }">{{ row.workerName || '待分配' }}</template>
        </el-table-column>
        <el-table-column label="处理时限" width="150">
          <template #default="{ row }">{{ fmtDateTime(row.deadline) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <el-button size="small" @click="openDetail(row)">详情</el-button>
              <el-button v-if="ASSIGNABLE.includes(row.status)" size="small" type="primary" @click="openAssign(row)">
                {{ row.workerName ? '改派' : '派单' }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>

    <el-dialog v-model="assignVisible" :title="`${assignForm.ticket?.workerName ? '改派' : '派单'} · ${assignForm.ticket?.code || ''}`" width="460px">
      <el-form label-position="top">
        <el-form-item label="维修人员">
          <el-select v-model="assignForm.workerId" placeholder="选择维修人员" style="width: 100%">
            <el-option v-for="worker in workers" :key="worker.id" :label="worker.name" :value="worker.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="派单说明">
          <el-input v-model="assignForm.note" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="例如：请今日 18:00 前到场处理" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="assignVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitAssign">确认派单</el-button>
        </div>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" title="工单详情" size="480px">
      <template v-if="current">
        <dl class="detail-grid">
          <div><dt>工单编号</dt><dd>{{ current.code }}</dd></div>
          <div><dt>状态</dt><dd><StatusTag :status="current.status" /></dd></div>
          <div><dt>报修人</dt><dd>{{ current.reporterName }}</dd></div>
          <div v-if="current.contact"><dt>联系方式</dt><dd>{{ current.contact }}</dd></div>
          <div><dt>空间</dt><dd>{{ current.roomName }}</dd></div>
          <div><dt>具体位置</dt><dd>{{ current.location }}</dd></div>
          <div><dt>维修人员</dt><dd>{{ current.workerName || '待分配' }}</dd></div>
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
        <el-button v-if="!isMock && current.status === 'PENDING_ACCEPTANCE' && current.acceptorId !== auth.user?.id"
          @click="takeOver(current)">接管验收</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getTicket, isMock, takeOverAcceptance } from '../service'
import RepairAttachmentLinks from '../RepairAttachmentLinks.vue'
import { useAuthStore } from '@/stores/auth'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { assignTicket, listAllTickets, loadWorkers, workers } from '../service'

const auth = useAuthStore()
const ASSIGNABLE = ['PENDING_ASSIGN', 'PENDING_REPAIR', 'REPAIRING']
const OPEN_STATUSES = ['PENDING_ASSIGN', 'PENDING_REPAIR', 'STARTING', 'REPAIRING', 'PENDING_ACCEPTANCE']

const tickets = ref([])
const loading = ref(false)
const scope = ref('open')
const assignVisible = ref(false)
const detailVisible = ref(false)
const submitting = ref(false)
const current = ref(null)
const assignForm = reactive({ ticket: null, workerId: null, note: '' })

const filtered = computed(() => tickets.value.filter((item) => scope.value === 'all' || OPEN_STATUSES.includes(item.status)))
const overdueCount = computed(() => tickets.value.filter(isOverdue).length)

function isOverdue(ticket) {
  return ['PENDING_ASSIGN', 'PENDING_REPAIR', 'REPAIRING'].includes(ticket.status) && new Date(ticket.deadline) < new Date()
}

async function load() {
  loading.value = true
  try {
    tickets.value = await listAllTickets()
  } finally {
    loading.value = false
  }
}

function openAssign(row) {
  assignForm.ticket = row
  assignForm.workerId = row.workerId || null
  assignForm.note = ''
  assignVisible.value = true
}

async function submitAssign() {
  if (!assignForm.workerId) {
    ElMessage.warning('请选择维修人员')
    return
  }
  submitting.value = true
  try {
    await assignTicket(assignForm.ticket.id, assignForm.workerId, assignForm.note.trim())
    ElMessage.success('已派单并通知维修人员')
    assignVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error.message || '派单失败')
  } finally {
    submitting.value = false
  }
}

async function takeOver(row) {
  try {
    const { value } = await ElMessageBox.prompt('请填写接管验收的原因', '接管验收', {
      inputValidator: (reason) => Boolean(reason?.trim()) || '请填写接管原因',
    })
    await takeOverAcceptance(row.id, auth.user.id, value.trim())
    await openDetail(row)
    ElMessage.success('已接管，可在完工验收中处理')
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message)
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

onMounted(() => {
  load()
  loadWorkers().catch((error) => ElMessage.error(error.message || '维修人员加载失败'))
})
</script>

<style scoped>
.overdue {
  color: var(--danger);
  font-weight: 600;
}

.block-title {
  margin: 22px 0 10px;
  font-size: 13px;
}
</style>
