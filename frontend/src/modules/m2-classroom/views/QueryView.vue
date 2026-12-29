<script setup>
import { computed, ref, watch } from 'vue'
import ApplicationActions from './ApplicationActions.vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getClassroomApplication, listClassroomApplications } from '@/api/m2-classroom'

const route = useRoute()
const approval = computed(() => route.name === 'm2-approvals')
const states = {
  PENDING_APPROVAL: '待审批', RESOURCE_CONFIRMING: '资源确认中', APPROVED: '已批准',
  REJECTED: '已驳回', CANCELLED: '已撤销', EXPIRED: '超时撤销', RESOURCE_CONFLICT: '资源冲突', ENDED: '已结束',
}
const steps = { WAITING: '未开始', PENDING: '待处理', APPROVED: '已通过', REJECTED: '已驳回', CLOSED: '已关闭' }
const filters = ref({})
const rows = ref([])
const page = ref(1)
const total = ref(0)
const loading = ref(false)
const detail = ref(null)
const visible = ref(false)
const format = value => new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false })
let listRequest = 0
let detailRequest = 0

async function search(next = 1) {
  const request = ++listRequest
  page.value = next
  loading.value = true
  rows.value = []
  const { roomId, status, range } = filters.value
  try {
    const result = await listClassroomApplications({
      view: approval.value ? 'approval' : 'mine', roomId: roomId || undefined, status: status || undefined,
      from: range?.[0].toISOString(), to: range?.[1].toISOString(), page: next, size: 20,
    })
    if (request !== listRequest) return
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    if (request === listRequest) {
      total.value = 0
      ElMessage.error(error.message)
    }
  } finally {
    if (request === listRequest) loading.value = false
  }
}

async function open(row) {
  const request = ++detailRequest
  try {
    const result = await getClassroomApplication(row.applicationId)
    if (request !== detailRequest) return
    detail.value = result
    visible.value = true
  } catch (error) {
    if (request === detailRequest) ElMessage.error(error.message)
  }
}

function reset() {
  detailRequest++
  visible.value = false
  detail.value = null
  filters.value = {}
  search()
}
watch(approval, reset, { immediate: true })
</script>

<template>
  <section>
    <h2>{{ approval ? '审批中心' : '我的教室申请' }}</h2>
    <el-form inline @submit.prevent="search()">
      <el-form-item label="教室 ID"><el-input v-model.trim="filters.roomId" clearable /></el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filters.status" clearable style="width: 160px">
          <el-option v-for="(label, key) in states" :key="key" :label="label" :value="key" />
        </el-select>
      </el-form-item>
      <el-form-item label="预约时段">
        <el-date-picker v-model="filters.range" type="datetimerange" start-placeholder="开始" end-placeholder="结束" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>
    <el-table v-loading="loading" :data="rows" empty-text="暂无符合条件的申请">
      <el-table-column prop="applicationNo" label="申请编号" min-width="155" />
      <el-table-column prop="roomId" label="教室 ID" />
      <el-table-column prop="organizationName" label="组织" />
      <el-table-column label="预约时段（北京时间）" min-width="190">
        <template #default="{ row }">{{ format(row.startAt) }}<br />至 {{ format(row.endAt) }}</template>
      </el-table-column>
      <el-table-column label="审批进度" min-width="135">
        <template #default="{ row }">{{ states[row.status] }}
            <span v-if="row.resourceStatus === 'RELEASING'"> · 资源释放处理中</span>
            <span v-if="row.resourceStatus === 'SYNC_FAILED'"> · 资源同步异常</span> {{ row.currentStepNo ? '第 ' + row.currentStepNo + ' 级' : '' }}</template>
      </el-table-column>
      <el-table-column label="操作">
        <template #default="{ row }"><el-button link type="primary" @click="open(row)">查看详情</el-button></template>
      </el-table-column>
    </el-table>
    <el-pagination layout="total, prev, pager, next" :total="total" :current-page="page" :page-size="20" @current-change="search" />
    <el-dialog v-model="visible" destroy-on-close title="申请详情与审批记录" width="min(92vw, 600px)">
      <div v-if="detail">
        <strong>{{ detail.applicationNo }} · {{ states[detail.status] }}</strong>
        <p>教室 {{ detail.roomId }} · {{ detail.organizationName }} · {{ detail.participantCount }} 人</p>
        <p>{{ format(detail.startAt) }} 至 {{ format(detail.endAt) }}（北京时间）</p>
        <p>用途　{{ detail.purpose }}</p>
        <el-timeline>
          <el-timeline-item v-for="task in detail.approvalTasks" :key="task.taskId"
            :type="task.stepNo === detail.currentStepNo ? 'primary' : 'info'"
            :timestamp="task.actedAt ? format(task.actedAt) : ''">
            第 {{ task.stepNo }} 级 · {{ task.stepName }} · {{ steps[task.status] }}
            <p v-if="task.opinion">{{ task.opinion }}</p>
          </el-timeline-item>
        </el-timeline>
        <ApplicationActions :key="detail.applicationId + '-' + detail.version" :detail="detail" :approval="approval"
          @refresh="visible = false; search(page)" />
      </div>
    </el-dialog>
  </section>
</template>

<style scoped>
.el-pagination { margin-top: 20px; }
.el-timeline { margin-top: 24px; }
p { overflow-wrap: anywhere; }
</style>
