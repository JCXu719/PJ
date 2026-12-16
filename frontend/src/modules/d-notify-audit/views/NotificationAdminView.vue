<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 通知服务" title="通知运维">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>通知总量</span>
        <strong>{{ total }}</strong>
        <small>当前筛选结果</small>
      </div>
      <div class="metric">
        <span>发送失败</span>
        <strong>{{ failedCount }}</strong>
        <small>需人工重发</small>
      </div>
      <div class="metric">
        <span>累计重试</span>
        <strong>{{ retrySum }}</strong>
        <small>重试次数</small>
      </div>
    </div>

    <SurfaceCard title="通知记录" icon="bell" flush>
      <div class="filter-bar surface-body">
        <el-date-picker v-model="filters.range" type="datetimerange" start-placeholder="起始时间"
          end-placeholder="结束时间" @change="load" />
        <el-input v-model="filters.businessId" placeholder="业务编号" clearable @keyup.enter="load" />
        <el-select v-model="filters.sourceModule" placeholder="全部来源模块" clearable @change="load">
          <el-option label="M1 自习座位" value="M1" />
          <el-option label="M2 整教室" value="M2" />
          <el-option label="M3 物业报修" value="M3" />
        </el-select>
        <el-select v-model="filters.status" placeholder="全部状态" clearable @change="load">
          <el-option label="已发送" value="SENT" />
          <el-option label="发送失败" value="FAILED" />
          <el-option label="待发送" value="PENDING" />
        </el-select>
        <el-button type="primary" @click="load">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="items" style="width: 100%">
        <el-table-column label="接收人" width="130">
          <template #default="{ row }">{{ receiverName(row.receiverId) }}</template>
        </el-table-column>
        <el-table-column label="来源 / 业务" min-width="190">
          <template #default="{ row }">
            <strong>{{ row.businessId }}</strong>
            <p class="text-xs faint mt-8">{{ moduleLabel(row.sourceModule) }} · {{ row.businessType }}</p>
          </template>
        </el-table-column>
        <el-table-column prop="notificationType" label="通知类型" width="130" />
        <el-table-column prop="content" label="内容" min-width="240" show-overflow-tooltip />
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="重试" width="80">
          <template #default="{ row }">{{ row.retryCount || 0 }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="155">
          <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-tooltip v-if="row.status === 'FAILED'" :content="row.errorMessage || '发送失败'" placement="top">
              <el-button size="small" type="warning" plain @click="retry(row)">重发</el-button>
            </el-tooltip>
            <span v-else class="text-xs faint">—</span>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { listNotifications, retryNotification } from '@/api/d-notify-audit'
import { listUsers } from '@/api/d-rbac'

const items = ref([])
const total = ref(0)
const loading = ref(false)
const userMap = ref({})
const filters = reactive({ businessId: '', sourceModule: '', status: '', range: null, operatorId: null })

const modules = { M1: 'M1 自习座位', M2: 'M2 整教室', M3: 'M3 物业报修' }
const failedCount = computed(() => items.value.filter((item) => item.status === 'FAILED').length)
const retrySum = computed(() => items.value.reduce((sum, item) => sum + (item.retryCount || 0), 0))

function moduleLabel(code) {
  return modules[code] || code
}

function receiverName(id) {
  return userMap.value[id] || `用户 #${id}`
}

async function loadUsers() {
  try {
    const page = await listUsers({ size: 100 })
    userMap.value = Object.fromEntries((page.items || []).map((user) => [user.id, user.realName]))
  } catch {
    userMap.value = {}
  }
}

async function load() {
  loading.value = true
  try {
    const page = await listNotifications({
      size: 50,
      ...(filters.range ? { createdFrom: filters.range[0].toISOString(), createdTo: filters.range[1].toISOString() } : {}),
      ...(filters.operatorId ? { operatorId: filters.operatorId } : {}),
      ...(filters.businessId ? { businessId: filters.businessId } : {}),
      ...(filters.sourceModule ? { sourceModule: filters.sourceModule } : {}),
      ...(filters.status ? { status: filters.status } : {}),
    })
    items.value = page.items || []
    total.value = page.total || 0
  } finally {
    loading.value = false
  }
}

const pendingRetryKeys = new Map()

async function retry(row) {
  try {
    const key = pendingRetryKeys.get(row.id) || Array.from(crypto.getRandomValues(new Uint8Array(16)),
      (n) => n.toString(16).padStart(2, '0')).join('')
    pendingRetryKeys.set(row.id, key)
    await retryNotification(row.id, key)
    pendingRetryKeys.delete(row.id)
    ElMessage.success('已受理重发')
    await load()
  } catch (error) {
    ElMessage.error(error.message || '重发失败')
  }
}

onMounted(() => {
  load()
  loadUsers()
})
</script>
