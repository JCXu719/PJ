<template>
  <div>
    <PageHeader eyebrow="M2 · 整教室预约与审批" title="审批中心">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>待我审批</span>
        <strong>{{ pending.length }}</strong>
        <small>当前角色：{{ auth.roleName }}</small>
      </div>
      <div class="metric">
        <span>临近超时</span>
        <strong>{{ urgentCount }}</strong>
        <small>剩余不足 6 小时</small>
      </div>
      <div class="metric">
        <span>全部申请</span>
        <strong>{{ all.length }}</strong>
        <small>全部申请</small>
      </div>
      <div class="metric">
        <span>已批准</span>
        <strong>{{ all.filter((item) => item.status === 'APPROVED').length }}</strong>
        <small>完成全部审批环节</small>
      </div>
    </div>

    <el-tabs v-model="tab" class="approval-tabs">
      <el-tab-pane :label="`待我审批（${pending.length}）`" name="pending">
        <div v-loading="loading" class="approval-list">
          <article v-for="item in pending" :key="item.id" class="approval-card">
            <header>
              <div>
                <strong>{{ item.code }}</strong>
                <span class="text-xs faint">{{ item.applicantName }} · {{ item.departmentName }}</span>
              </div>
              <StatusTag :status="item.status" />
            </header>
            <dl class="detail-grid">
              <div><dt>教室</dt><dd>{{ item.roomName }}</dd></div>
              <div><dt>时段</dt><dd>{{ item.date }} {{ item.start }}-{{ item.end }}</dd></div>
              <div><dt>人数</dt><dd>{{ item.headcount }} 人</dd></div>
              <div><dt>当前环节</dt><dd>第 {{ item.currentStep + 1 }} 级 · {{ currentRole(item) }}</dd></div>
            </dl>
            <p class="purpose">{{ item.purpose }}</p>
            <footer>
              <span class="deadline" :class="{ urgent: hoursLeft(item) < 6 }">
                <AppIcon name="clock" size="sm" />
                剩余 {{ hoursLeft(item) }} 小时
              </span>
              <div class="inline-actions">
                <el-button size="small" type="danger" plain @click="reject(item)">驳回</el-button>
                <el-button size="small" type="primary" @click="approve(item)">通过</el-button>
              </div>
            </footer>
          </article>
          <EmptyState v-if="!loading && !pending.length" title="没有待审批申请" />
        </div>
      </el-tab-pane>

      <el-tab-pane label="全部申请" name="all">
        <SurfaceCard title="申请总览" icon="clipboard" flush>
          <el-table v-loading="loading" :data="all" style="width: 100%">
            <el-table-column prop="code" label="申请编号" width="170" />
            <el-table-column prop="applicantName" label="申请人" width="100" />
            <el-table-column prop="roomName" label="教室" min-width="160" />
            <el-table-column label="时段" width="190">
              <template #default="{ row }">{{ row.date }} {{ row.start }}-{{ row.end }}</template>
            </el-table-column>
            <el-table-column label="进度" width="170">
              <template #default="{ row }">
                <StatusTag :status="row.status" />
                <span class="text-xs faint">&nbsp;{{ row.currentStep }}/{{ row.steps.length }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="purpose" label="用途" min-width="180" show-overflow-tooltip />
          </el-table>
        </SurfaceCard>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { approveApplication, listAllApplications, listPendingForRole, rejectApplication } from '../service.mock'

const auth = useAuthStore()
const tab = ref('pending')
const pending = ref([])
const all = ref([])
const loading = ref(false)

const urgentCount = computed(() => pending.value.filter((item) => hoursLeft(item) < 6).length)

function currentRole(item) {
  return item.steps[item.currentStep]?.roleName || '—'
}

function hoursLeft(item) {
  return Math.max(0, Math.round((new Date(item.deadline) - Date.now()) / 3600000))
}

async function load() {
  loading.value = true
  try {
    const [pendingList, allList] = await Promise.all([
      listPendingForRole(auth.roleCode),
      listAllApplications(),
    ])
    pending.value = pendingList
    all.value = allList
  } finally {
    loading.value = false
  }
}

async function approve(item) {
  try {
    const { value } = await ElMessageBox.prompt('审批意见（可留空，默认“同意”）', `通过申请 ${item.code}`, {
      confirmButtonText: '确认通过',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：用途合理，同意使用',
    })
    await approveApplication(item.id, value?.trim(), auth.user.realName)
    ElMessage.success(item.status === 'APPROVED' ? '已通过，申请完成' : '已通过，流转至下一级审批')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '审批失败')
  }
}

async function reject(item) {
  try {
    const { value } = await ElMessageBox.prompt('请填写驳回理由，将通知申请人。', `驳回申请 ${item.code}`, {
      confirmButtonText: '确认驳回',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：该时段教室已有整教室占用',
      inputValidator: (value) => (value && value.trim().length >= 4) || '驳回理由至少 4 个字',
    })
    await rejectApplication(item.id, value.trim(), auth.user.realName)
    ElMessage.success('已驳回并通知申请人')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '驳回失败')
  }
}

onMounted(load)
</script>

<style scoped>
.approval-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 16px;
}

.approval-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px 20px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 14px;
}

.approval-card header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
}

.approval-card header strong {
  display: block;
  font-size: 14.5px;
}

.approval-card header .text-xs {
  display: block;
  margin-top: 4px;
}

.approval-card .detail-grid {
  margin: 0;
}

.purpose {
  margin: 0;
  padding: 10px 12px;
  border-radius: 9px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--ink-soft);
  background: var(--surface-soft);
}

.approval-card footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}

.deadline {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--ink-soft);
}

.deadline.urgent {
  color: var(--danger);
  font-weight: 600;
}

.approval-tabs {
  margin-top: 4px;
}
</style>
