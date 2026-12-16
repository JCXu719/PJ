<template>
  <div>
    <PageHeader eyebrow="M3 · 物业报修" title="我的报修">
      <template #actions>
        <el-button type="primary" @click="$router.push('/repairs/new')">
          <AppIcon name="plus" />&nbsp;新建报修
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>待派单</span>
        <strong>{{ count('PENDING_ASSIGN') }}</strong>
        <small>等待运营分配维修人员</small>
      </div>
      <div class="metric">
        <span>处理中</span>
        <strong>{{ count('PENDING_REPAIR') + count('REPAIRING') }}</strong>
        <small>待维修与维修中</small>
      </div>
      <div class="metric">
        <span>待验收</span>
        <strong>{{ count('PENDING_ACCEPTANCE') }}</strong>
        <small>维修人员已提交完工</small>
      </div>
      <div class="metric">
        <span>已完成</span>
        <strong>{{ count('COMPLETED') }}</strong>
        <small>验收通过并解除下架</small>
      </div>
    </div>

    <SurfaceCard title="工单列表" icon="clipboard" flush>
      <div class="filter-bar surface-body">
        <el-select v-model="statusFilter" placeholder="全部状态" clearable>
          <el-option label="待派单" value="PENDING_ASSIGN" />
          <el-option label="待维修" value="PENDING_REPAIR" />
          <el-option label="维修中" value="REPAIRING" />
          <el-option label="待验收" value="PENDING_ACCEPTANCE" />
          <el-option label="已完成" value="COMPLETED" />
          <el-option label="已取消" value="CANCELLED" />
        </el-select>
        <div class="filter-bar-spacer" />
        <span class="text-xs faint">共 {{ filtered.length }} 条</span>
      </div>

      <el-table v-loading="loading" :data="filtered" style="width: 100%">
        <el-table-column label="工单编号 / 空间" min-width="210">
          <template #default="{ row }">
            <strong>{{ row.code }}</strong>
            <p class="text-xs faint mt-8">{{ row.roomName }}<template v-if="row.seatNo"> · 座位 {{ row.seatNo }}</template></p>
          </template>
        </el-table-column>
        <el-table-column label="故障" min-width="200">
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
        <el-table-column label="提交时间" width="155">
          <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <el-button size="small" @click="openDetail(row)">详情</el-button>
              <el-button v-if="CANCELLABLE.includes(row.status)" size="small" type="danger" plain @click="cancel(row)">撤销</el-button>
              <el-button v-if="row.status === 'COMPLETED' && !row.evaluation" size="small" type="primary" @click="openEvaluate(row)">评价</el-button>
              <span v-if="row.status === 'COMPLETED' && row.evaluation" class="text-xs faint">已评价</span>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>

    <el-drawer v-model="detailVisible" title="工单详情" size="500px">
      <template v-if="current">
        <dl class="detail-grid">
          <div><dt>工单编号</dt><dd>{{ current.code }}</dd></div>
          <div><dt>状态</dt><dd><StatusTag :status="current.status" /></dd></div>
          <div><dt>空间</dt><dd>{{ current.roomName }}</dd></div>
          <div><dt>座位号</dt><dd>{{ current.seatNo || '—' }}</dd></div>
          <div><dt>故障类型</dt><dd>{{ current.faultType }}</dd></div>
          <div><dt>具体位置</dt><dd>{{ current.location }}</dd></div>
          <div><dt>维修人员</dt><dd>{{ current.workerName || '待分配' }}</dd></div>
          <div><dt>处理时限</dt><dd>{{ fmtDateTime(current.deadline) }}</dd></div>
        </dl>
        <h4 class="block-title">故障描述</h4>
        <p class="text-sm muted">{{ current.description }}</p>

        <div v-if="current.evaluation" class="evaluation">
          <h4 class="block-title">服务评价</h4>
          <el-rate :model-value="current.evaluation.score" disabled />
          <p class="text-sm muted">{{ current.evaluation.comment || '无意见' }}</p>
        </div>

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

    <el-dialog v-model="evaluateVisible" title="服务评价" width="440px">
      <div class="evaluate-form">
        <el-rate v-model="evaluation.score" show-text :texts="['很差', '较差', '一般', '满意', '非常满意']" />
        <el-input v-model="evaluation.comment" type="textarea" :rows="3" maxlength="120" show-word-limit placeholder="补充你的评价（可选）" />
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="evaluateVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitEvaluation">提交评价</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getTicket } from '../service'
import RepairAttachmentLinks from '../RepairAttachmentLinks.vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { cancelTicket, evaluateTicket, listMyTickets } from '../service'

const CANCELLABLE = ['PENDING_ASSIGN', 'PENDING_REPAIR']

const auth = useAuthStore()
const tickets = ref([])
const loading = ref(false)
const statusFilter = ref('')
const detailVisible = ref(false)
const evaluateVisible = ref(false)
const current = ref(null)
const submitting = ref(false)
const evaluation = reactive({ score: 5, comment: '' })

const filtered = computed(() => tickets.value.filter((item) => !statusFilter.value || item.status === statusFilter.value))

function count(status) {
  return tickets.value.filter((item) => item.status === status).length
}

function isOverdue(ticket) {
  return ['PENDING_ASSIGN', 'PENDING_REPAIR', 'REPAIRING'].includes(ticket.status) && new Date(ticket.deadline) < new Date()
}

async function load() {
  loading.value = true
  try {
    tickets.value = await listMyTickets(auth.user?.id)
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

function openEvaluate(row) {
  current.value = row
  evaluation.score = 5
  evaluation.comment = ''
  evaluateVisible.value = true
}

async function submitEvaluation() {
  submitting.value = true
  try {
    const updated = await evaluateTicket(current.value.id, evaluation.score, evaluation.comment.trim())
    const index = tickets.value.findIndex((item) => item.id === updated.id)
    if (index > -1) tickets.value[index] = updated
    evaluateVisible.value = false
    ElMessage.success('评价已提交，感谢反馈')
  } catch (error) {
    ElMessage.error(error.message || '评价失败')
  } finally {
    submitting.value = false
  }
}

async function cancel(row) {
  try {
    const { value } = await ElMessageBox.prompt('请填写撤销原因（如误报、问题已自行解决）。', `撤销工单 ${row.code}`, {
      confirmButtonText: '确认撤销',
      cancelButtonText: '返回',
      inputValidator: (value) => (value && value.trim().length >= 2) || '请填写撤销原因',
    })
    await cancelTicket(row.id, value.trim(), auth.user.realName)
    ElMessage.success('工单已撤销')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '撤销失败')
  }
}

onMounted(load)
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

.evaluate-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.evaluation {
  margin-top: 6px;
}
</style>
