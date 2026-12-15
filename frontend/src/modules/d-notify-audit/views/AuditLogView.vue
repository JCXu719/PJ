<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 操作审计" title="操作审计">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>审计记录</span>
        <strong>{{ total }}</strong>
        <small>当前筛选结果</small>
      </div>
      <div class="metric">
        <span>成功操作</span>
        <strong>{{ countBy('SUCCESS') }}</strong>
        <small>状态正常流转</small>
      </div>
      <div class="metric">
        <span>被拒绝</span>
        <strong>{{ countBy('DENIED') }}</strong>
        <small>越权或不符合规则</small>
      </div>
      <div class="metric">
        <span>失败操作</span>
        <strong>{{ countBy('FAILURE') }}</strong>
        <small>需结合日志排查</small>
      </div>
    </div>

    <SurfaceCard title="审计流水" icon="audit" flush>
      <div class="filter-bar surface-body">
        <el-date-picker v-model="filters.range" type="datetimerange" start-placeholder="起始时间"
          end-placeholder="结束时间" @change="load" />
        <el-input-number v-model="filters.operatorId" :min="1" :controls="false"
          placeholder="操作人 ID" @change="load" />
        <el-input v-model="filters.businessId" placeholder="业务编号，如 RES-2026..." clearable @keyup.enter="load" />
        <el-select v-model="filters.sourceModule" placeholder="全部来源模块" clearable @change="load">
          <el-option label="M1 自习座位" value="M1" />
          <el-option label="M2 整教室" value="M2" />
          <el-option label="M3 物业报修" value="M3" />
          <el-option label="D 公共层" value="D" />
        </el-select>
        <el-select v-model="filters.result" placeholder="全部结果" clearable @change="load">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="失败" value="FAILURE" />
          <el-option label="拒绝" value="DENIED" />
        </el-select>
        <el-button type="primary" @click="load">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="items" style="width: 100%">
        <el-table-column label="发生时间" width="160">
          <template #default="{ row }">{{ fmtDateTime(row.occurredAt) }}</template>
        </el-table-column>
        <el-table-column label="来源 / 业务" min-width="200">
          <template #default="{ row }">
            <strong>{{ row.businessId }}</strong>
            <p class="text-xs faint mt-8">{{ moduleLabel(row.sourceModule) }} · {{ row.businessType }}</p>
          </template>
        </el-table-column>
        <el-table-column prop="action" label="操作" width="170" />
        <el-table-column label="状态流转" width="210">
          <template #default="{ row }">
            <span class="flow">
              <StatusTag v-if="row.beforeStatus" :status="row.beforeStatus" />
              <span class="text-xs faint">→</span>
              <StatusTag v-if="row.afterStatus" :status="row.afterStatus" />
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="detail" label="说明" min-width="200" show-overflow-tooltip />
        <el-table-column label="操作人" width="110">
          <template #default="{ row }">{{ operatorName(row.operatorId) }}</template>
        </el-table-column>
        <el-table-column label="结果" width="90">
          <template #default="{ row }"><StatusTag :status="row.result" /></template>
        </el-table-column>
      </el-table>
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { listAuditLogs } from '@/api/d-notify-audit'
import { listUsers } from '@/api/d-rbac'

const items = ref([])
const total = ref(0)
const loading = ref(false)
const userMap = ref({})
const filters = reactive({ businessId: '', sourceModule: '', result: '', range: null, operatorId: null })

const modules = { M1: 'M1 自习座位', M2: 'M2 整教室', M3: 'M3 物业报修', D: 'D 公共层' }

function moduleLabel(code) {
  return modules[code] || code
}

function operatorName(id) {
  if (!id) return '系统'
  return userMap.value[id] || `用户 #${id}`
}

function countBy(result) {
  return items.value.filter((item) => item.result === result).length
}

async function load() {
  loading.value = true
  try {
    const page = await listAuditLogs({
      size: 50,
      ...(filters.range ? { createdFrom: filters.range[0].toISOString(), createdTo: filters.range[1].toISOString() } : {}),
      ...(filters.operatorId ? { operatorId: filters.operatorId } : {}),
      ...(filters.businessId ? { businessId: filters.businessId } : {}),
      ...(filters.sourceModule ? { sourceModule: filters.sourceModule } : {}),
      ...(filters.result ? { result: filters.result } : {}),
    })
    items.value = page.items || []
    total.value = page.total || 0
  } finally {
    loading.value = false
  }
}

async function loadUsers() {
  try {
    const page = await listUsers({ size: 100 })
    userMap.value = Object.fromEntries((page.items || []).map((user) => [user.id, user.realName]))
  } catch {
    userMap.value = {}
  }
}

onMounted(() => {
  load()
  loadUsers()
})
</script>

<style scoped>
.flow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
</style>
