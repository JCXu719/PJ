<template>
  <div>
    <PageHeader eyebrow="M3 · 物业报修" title="我的维修工单">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>待开始</span>
        <strong>{{ count('PENDING_REPAIR') }}</strong>
        <small>已派单，等待到场</small>
      </div>
      <div class="metric">
        <span>维修中</span>
        <strong>{{ count('REPAIRING') }}</strong>
        <small>需关注处理时限</small>
      </div>
      <div class="metric">
        <span>待验收</span>
        <strong>{{ count('PENDING_ACCEPTANCE') }}</strong>
        <small>已提交完工</small>
      </div>
      <div class="metric">
        <span>即将超时</span>
        <strong>{{ urgentCount }}</strong>
        <small>剩余不足 2 小时</small>
      </div>
    </div>

    <SurfaceCard title="工单队列" icon="wrench" flush>
      <div class="filter-bar surface-body">
        <el-radio-group v-model="statusFilter">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="PENDING_REPAIR">待开始</el-radio-button>
          <el-radio-button value="REPAIRING">维修中</el-radio-button>
          <el-radio-button value="PENDING_ACCEPTANCE">待验收</el-radio-button>
        </el-radio-group>
        <div class="filter-bar-spacer" />
        <span class="text-xs faint">维修人员：{{ auth.user?.realName }}</span>
      </div>

      <div v-loading="loading" class="ticket-list">
        <article v-for="ticket in filtered" :key="ticket.id" class="ticket-card">
          <header>
            <div>
              <strong>{{ ticket.code }}</strong>
              <p class="text-xs faint mt-8">{{ ticket.roomName }} · {{ ticket.location }}</p>
            </div>
            <StatusTag :status="ticket.status" />
          </header>
          <p class="desc">{{ ticket.description }}</p>
          <dl class="detail-grid">
            <div><dt>故障类型</dt><dd>{{ ticket.faultType }}</dd></div>
            <div><dt>报修人</dt><dd>{{ ticket.reporterName }}</dd></div>
            <div><dt>处理时限</dt><dd :class="{ overdue: isUrgent(ticket) }">{{ fmtDateTime(ticket.deadline) }}</dd></div>
            <div><dt>提交时间</dt><dd>{{ fmtDateTime(ticket.createdAt) }}</dd></div>
          </dl>
          <footer>
            <el-button size="small" @click="openDetail(ticket)">处理轨迹</el-button>
            <el-button v-if="ticket.status === 'PENDING_REPAIR'" size="small" type="primary" @click="start(ticket)">开始维修</el-button>
            <el-button v-if="ticket.status === 'REPAIRING'" size="small" @click="openProgress(ticket)">更新进度</el-button>
            <el-button v-if="ticket.status === 'REPAIRING'" size="small" type="primary" @click="openComplete(ticket)">提交完工</el-button>
          </footer>
        </article>
        <EmptyState v-if="!loading && !filtered.length" title="暂无工单" />
      </div>
    </SurfaceCard>

    <el-drawer v-model="detailVisible" title="处理轨迹" size="460px">
      <template v-if="current">
        <dl class="detail-grid">
          <div><dt>工单编号</dt><dd>{{ current.code }}</dd></div>
          <div><dt>状态</dt><dd><StatusTag :status="current.status" /></dd></div>
          <div><dt>空间</dt><dd>{{ current.roomName }}</dd></div>
          <div><dt>位置</dt><dd>{{ current.location }}</dd></div>
        </dl>
        <p class="text-sm muted mt-20">{{ current.description }}</p>
        <el-timeline class="mt-20">
          <el-timeline-item v-for="(event, index) in current.timeline" :key="index" :timestamp="fmtDateTime(event.time)" placement="top">
            <strong class="text-sm">{{ event.action }}</strong>
            <span class="text-xs faint"> · {{ event.actor }}</span>
            <p class="text-xs muted">{{ event.note }}</p>
          </el-timeline-item>
        </el-timeline>
        <p v-if="current.contact">报修联系方式 {{ current.contact }}</p>
        <RepairAttachmentLinks :ticket="current" />
      </template>
    </el-drawer>

    <el-dialog v-model="progressVisible" title="更新维修进度" width="460px">
      <el-input v-model="progressNote" type="textarea" :rows="4" maxlength="160" show-word-limit placeholder="例如：已更换备件，等待通电测试" />
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="progressVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitProgress">保存进度</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="completeVisible" title="提交完工" width="480px">
      <input v-if="!isMock" type="file" multiple accept="image/png,image/jpeg,image/webp" @change="resultFiles = Array.from($event.target.files)" />
      <el-input v-model="completeResult" type="textarea" :rows="4" maxlength="200" show-word-limit placeholder="说明维修内容与测试结果，例如：更换两根 LED 灯管，通电测试正常" />
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="completeVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitComplete">提交完工</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getTicket, isMock, uploadAttachment } from '../service'
import RepairAttachmentLinks from '../RepairAttachmentLinks.vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { addProgress, listWorkerTickets, startRepair, submitCompletion } from '../service'

const auth = useAuthStore()
const tickets = ref([])
const loading = ref(false)
const statusFilter = ref('')
const detailVisible = ref(false)
const progressVisible = ref(false)
const completeVisible = ref(false)
const submitting = ref(false)
const current = ref(null)
const progressNote = ref('')
const completeResult = ref('')
const resultFiles = ref([])
let refreshTimer

const filtered = computed(() => tickets.value.filter((item) => !statusFilter.value || item.status === statusFilter.value))
const urgentCount = computed(() => tickets.value.filter((item) => isUrgent(item)).length)

function count(status) {
  return tickets.value.filter((item) => item.status === status).length
}

function isUrgent(ticket) {
  if (!['PENDING_REPAIR', 'REPAIRING'].includes(ticket.status)) return false
  const left = new Date(ticket.deadline) - Date.now()
  return left < 2 * 3600000
}

async function load() {
  loading.value = true
  try {
    tickets.value = await listWorkerTickets(auth.user?.realName)
  } finally {
    loading.value = false
  }
}

async function openDetail(ticket) {
  try {
    current.value = await getTicket(ticket)
    detailVisible.value = true
  } catch (error) {
    ElMessage.error(error.message)
  }
}

async function start(ticket) {
  try {
    await startRepair(ticket.id, auth.user.realName)
    ElMessage.success(isMock ? '已开始维修' : '已申请开始维修，等待下架确认')
    await load()
  } catch (error) {
    ElMessage.error(error.message || '操作失败')
  }
}

function openProgress(ticket) {
  current.value = ticket
  progressNote.value = ''
  progressVisible.value = true
}

async function submitProgress() {
  if (progressNote.value.trim().length < 2) {
    ElMessage.warning('请填写维修进度说明')
    return
  }
  submitting.value = true
  try {
    await addProgress(current.value.id, progressNote.value.trim(), auth.user.realName)
    ElMessage.success('进度已更新')
    progressVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error.message || '更新失败')
  } finally {
    submitting.value = false
  }
}

function openComplete(ticket) {
  current.value = ticket
  completeResult.value = ''
  resultFiles.value = []
  completeVisible.value = true
}

async function submitComplete() {
  if (completeResult.value.trim().length < 4) {
    ElMessage.warning('请填写维修结果说明')
    return
  }
  submitting.value = true
  try {
    if (resultFiles.value.length > 5) {
      ElMessage.warning('完工照片最多上传 5 张')
      return
    }
    const attachmentIds = await Promise.all(resultFiles.value.map((file) => uploadAttachment(file, 'RESULT')))
    await submitCompletion(current.value.id, completeResult.value.trim(), auth.user.realName, attachmentIds)
    ElMessage.success('已提交完工，等待验收')
    completeVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  load()
  if (!isMock) refreshTimer = setInterval(() => {
    if (!loading.value && tickets.value.some((ticket) => ticket.status === 'STARTING')) load()
  }, 3000)
})
onUnmounted(() => clearInterval(refreshTimer))
</script>

<style scoped>
.ticket-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(360px, 1fr));
  gap: 16px;
  padding: 20px 22px;
}

.ticket-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px 20px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
}

.ticket-card header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}

.ticket-card header strong {
  font-size: 14.5px;
}

.desc {
  margin: 0;
  padding: 10px 12px;
  border-radius: 9px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--ink-soft);
  background: var(--surface-soft);
}

.ticket-card .detail-grid {
  margin: 0;
}

.ticket-card footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}

.overdue {
  color: var(--danger);
  font-weight: 600;
}
</style>
