<template>
  <div>
    <PageHeader eyebrow="M2 · 整教室预约与审批" title="我的教室申请">
      <template #actions>
        <el-button type="primary" @click="$router.push('/classrooms/apply')">
          <AppIcon name="plus" />&nbsp;发起申请
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>审批中</span>
        <strong>{{ count('PENDING_APPROVAL') + count('RESOURCE_CONFIRMING') }}</strong>
        <small>含等待教室确认</small>
      </div>
      <div class="metric">
        <span>已批准</span>
        <strong>{{ count('APPROVED') }}</strong>
        <small>已占用教室并通知</small>
      </div>
      <div class="metric">
        <span>已驳回 / 超时</span>
        <strong>{{ count('REJECTED') + count('EXPIRED') }}</strong>
        <small>需调整后重新申请</small>
      </div>
      <div class="metric">
        <span>全部申请</span>
        <strong>{{ applications.length }}</strong>
        <small>当前账号提交</small>
      </div>
    </div>

    <SurfaceCard title="申请记录" icon="clipboard" flush>
      <div class="filter-bar surface-body">
        <el-radio-group v-model="statusFilter">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="PENDING_APPROVAL">审批中</el-radio-button>
          <el-radio-button value="APPROVED">已批准</el-radio-button>
          <el-radio-button value="REJECTED">已驳回</el-radio-button>
          <el-radio-button value="EXPIRED">已超时</el-radio-button>
        </el-radio-group>
        <div class="filter-bar-spacer" />
      </div>

      <el-table v-loading="loading" :data="filtered" style="width: 100%">
        <el-table-column label="申请编号 / 用途" min-width="220">
          <template #default="{ row }">
            <strong>{{ row.code }}</strong>
            <p class="text-xs faint mt-8">{{ row.purpose }}</p>
          </template>
        </el-table-column>
        <el-table-column label="教室" min-width="160">
          <template #default="{ row }">{{ row.roomName }}</template>
        </el-table-column>
        <el-table-column label="使用时段" width="190">
          <template #default="{ row }">
            {{ row.date }} {{ row.start }} - {{ row.end }}
            <p class="text-xs faint mt-8">{{ row.headcount }} 人 · {{ row.organization }}</p>
          </template>
        </el-table-column>
        <el-table-column label="审批进度" width="190">
          <template #default="{ row }">
            <StatusTag :status="row.status" />
            <p class="text-xs faint mt-8">{{ progressText(row) }}</p>
          </template>
        </el-table-column>
        <el-table-column label="截止时间" width="150">
          <template #default="{ row }">{{ fmtDateTime(row.deadline) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <el-button size="small" @click="openDetail(row)">详情</el-button>
              <el-button v-if="OPEN.includes(row.status)" size="small" type="danger" plain @click="cancel(row)">撤销</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>

    <el-drawer v-model="detailVisible" title="申请详情" size="480px">
      <template v-if="current">
        <dl class="detail-grid">
          <div><dt>申请编号</dt><dd>{{ current.code }}</dd></div>
          <div><dt>当前状态</dt><dd><StatusTag :status="current.status" /></dd></div>
          <div><dt>使用教室</dt><dd>{{ current.roomName }}</dd></div>
          <div><dt>使用时段</dt><dd>{{ current.date }} {{ current.start }}-{{ current.end }}</dd></div>
          <div><dt>使用人数</dt><dd>{{ current.headcount }} 人</dd></div>
          <div><dt>使用单位</dt><dd>{{ current.organization }}</dd></div>
        </dl>
        <h4 class="block-title">使用用途</h4>
        <p class="text-sm muted">{{ current.purpose }}</p>

        <h4 class="block-title">审批轨迹</h4>
        <el-steps direction="vertical" :active="activeStep" finish-status="success">
          <el-step v-for="step in current.steps" :key="step.level" :title="`${step.roleName}（第 ${step.level} 级）`">
            <template #description>
              <div class="step-desc">
                <StatusTag :status="step.status" />
                <span v-if="step.handledBy">{{ step.handledBy }} · {{ fmtDateTime(step.handledAt) }}</span>
                <span v-if="step.comment">「{{ step.comment }}」</span>
              </div>
            </template>
          </el-step>
        </el-steps>

        <div v-if="current.cancelReason" class="cancel-note">撤销原因：{{ current.cancelReason }}</div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { cancelApplication, listMyApplications, OPEN } from '../service.mock'

const auth = useAuthStore()
const applications = ref([])
const loading = ref(false)
const statusFilter = ref('')
const detailVisible = ref(false)
const current = ref(null)

const filtered = computed(() => applications.value.filter((item) => !statusFilter.value || item.status === statusFilter.value))
const activeStep = computed(() => current.value?.currentStep ?? 0)

function count(status) {
  return applications.value.filter((item) => item.status === status).length
}

function progressText(row) {
  if (row.status === 'APPROVED') return '全部审批完成'
  if (row.status === 'REJECTED') return '已驳回'
  if (row.status === 'EXPIRED') return '审批超时自动撤销'
  if (row.status === 'CANCELLED') return '申请人已撤销'
  const step = row.steps[row.currentStep]
  return step ? `等待${step.roleName}审批（第 ${step.level} 级）` : '—'
}

async function load() {
  loading.value = true
  try {
    applications.value = await listMyApplications(auth.user?.id)
  } finally {
    loading.value = false
  }
}

function openDetail(row) {
  current.value = row
  detailVisible.value = true
}

async function cancel(row) {
  try {
    const { value } = await ElMessageBox.prompt('请填写撤销原因，撤销后不可恢复。', `撤销申请 ${row.code}`, {
      confirmButtonText: '确认撤销',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：排课调整，不再需要借用',
      inputValidator: (value) => (value && value.trim().length >= 2) || '请填写撤销原因',
    })
    await cancelApplication(row.id, value.trim())
    ElMessage.success('申请已撤销')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '撤销失败')
  }
}

onMounted(load)
</script>

<style scoped>
.block-title {
  margin: 22px 0 10px;
  font-size: 13px;
}

.step-desc {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding-bottom: 10px;
  font-size: 12px;
  color: var(--ink-soft);
}

.cancel-note {
  margin-top: 18px;
  padding: 12px 14px;
  border-radius: 9px;
  font-size: 12.5px;
  color: var(--danger);
  background: rgba(192, 62, 62, 0.08);
}
</style>
