<template>
  <el-button @click="open">{{ admin ? '违约管理' : '违约明细' }}</el-button>
  <el-dialog v-model="visible" :title="admin ? '违约管理' : '我的违约记录'" width="min(940px, 94vw)"
    append-to-body :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving"
    @close="requestId++">
    <p class="explanation">仅有效记录计入自然月违约次数。更正误记后，原预约仍保留取消记录。</p>
    <div class="filters">
      <el-input v-if="admin" v-model="student" clearable placeholder="学生 ID" aria-label="学生 ID"
        style="width: 160px" @keyup.enter="search" @clear="search" />
      <el-select v-model="status" aria-label="违约状态" style="width: 140px" @change="search">
        <el-option label="全部状态" value="" />
        <el-option label="有效" value="VALID" />
        <el-option label="已撤销" value="REVOKED" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-table v-else v-loading="loading" :data="items" :empty-text="loading ? '正在查询…' : '没有符合条件的违约记录'">
      <el-table-column v-if="admin" label="学生" min-width="116">
        <template #default="{ row }">{{ row.studentName || '学生' }} · {{ row.studentId }}</template>
      </el-table-column>
      <el-table-column label="关联预约" min-width="190">
        <template #default="{ row }">
          <template v-if="byId.has(row.reservationId)">
            <div>{{ byId.get(row.reservationId).code }}</div>
            <small>{{ byId.get(row.reservationId).roomName }} · 座位 {{ byId.get(row.reservationId).seatNo }}</small>
          </template>
          <span v-else>预约 ID {{ row.reservationId }}</span>
        </template>
      </el-table-column>
      <el-table-column label="违约时间与类型" min-width="160">
        <template #default="{ row }">
          <div>{{ fmtDateTime(row.occurredAt) }}</div>
          <small>{{ row.violationType === 'NO_SHOW' ? '超时未签到' : row.violationType }}</small>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="92">
        <template #default="{ row }">
          <el-tag :type="row.status === 'VALID' ? 'danger' : 'info'">{{ row.status === 'VALID' ? '有效' : '已撤销' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="更正记录" min-width="180">
        <template #default="{ row }">
          <template v-if="row.status === 'REVOKED'">
            <div class="reason">{{ row.correctionReason }}</div>
            <small>{{ fmtDateTime(row.correctedAt) }}<span v-if="admin"> · 操作人 {{ row.correctedBy }}</span></small>
          </template>
          <el-button v-else-if="canCorrect(row)" link type="primary" :disabled="saving" @click="correct(row)">更正误记</el-button>
          <span v-else>—</span>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-if="!error && total" :current-page="page" :page-size="size" :total="total"
      layout="total, prev, pager, next" class="mt-16" @current-change="load" />
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { fmtDateTime } from '@/utils/date'
import { listViolations, correctViolation } from '../service'

const props = defineProps({ admin: Boolean, bookings: { type: Array, required: true } })
const emit = defineEmits(['refresh'])
const auth = useAuthStore()
const byId = computed(() => new Map(props.bookings.map(b => [b.id, b])))
const visible = ref(false)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const student = ref('')
const status = ref('')
const items = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
let requestId = 0
let filters = {}

function open() {
  student.value = ''
  status.value = ''
  visible.value = true
  return search()
}

function search() {
  const id = student.value.trim()
  if (props.admin && id && (!/^[1-9]\d*$/.test(id) || !Number.isSafeInteger(Number(id)))) {
    ElMessage.warning('请填写有效的学生 ID')
    return
  }
  filters = { viewMode: props.admin ? 'ADMIN' : 'SELF' }
  if (props.admin && id) filters.studentId = Number(id)
  if (status.value) filters.status = status.value
  return load(1)
}

async function load(target) {
  const current = ++requestId
  loading.value = true
  error.value = ''
  items.value = []
  try {
    const result = await listViolations({ ...filters, page: target, size }, auth.user)
    if (current !== requestId) return
    const lastPage = Math.max(1, Math.ceil(result.total / size))
    if (target > lastPage) return load(lastPage)
    items.value = result.items
    total.value = result.total
    page.value = target
  } catch (e) {
    if (current === requestId) error.value = e.message || '查询失败，请重新查询'
  } finally {
    if (current === requestId) loading.value = false
  }
}

function canCorrect(row) {
  return props.admin && auth.roleCode === 'SUPER_ADMIN' && row.status === 'VALID'
}

async function correct(row) {
  if (!canCorrect(row) || saving.value) return
  saving.value = true
  try {
    const booking = byId.value.get(row.reservationId)
    const label = booking?.code || ('预约 ID ' + row.reservationId)
    const { value } = await ElMessageBox.prompt(
      '确认撤销' + (row.studentName || '学生') + '（ID ' + row.studentId + '）的未签到违约？关联' + label + '。系统将重新核算该月暂停限制。',
      '更正误记', {
        inputType: 'textarea', inputPlaceholder: '填写核实情况及更正原因，最多 255 个字符',
        inputValidator: validateReason, confirmButtonText: '确认撤销违约', cancelButtonText: '返回',
        closeOnClickModal: false,
      })
    if (!canCorrect(row) || validateReason(value) !== true) return
    await correctViolation(row.id, value.trim(), auth.user)
    ElMessage.success('违约记录已撤销')
    await load(page.value)
    emit('refresh')
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e.message || '更正失败')
    if (e.code === 'VIOLATION_ALREADY_REVOKED') await load(page.value)
  } finally {
    saving.value = false
  }
}

function validateReason(value) {
  if (!value?.trim()) return '请填写更正原因'
  return value.trim().length <= 255 || '更正原因不能超过 255 个字符'
}
</script>

<style scoped>
.filters { display: flex; gap: 12px; flex-wrap: wrap; margin: 14px 0; }
.explanation, small { color: var(--ink-soft); }
.reason { overflow-wrap: anywhere; }
</style>
