<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 通知服务" title="我的通知">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <div class="metric">
        <span>全部通知</span>
        <strong>{{ total }}</strong>
        <small>当前身份：{{ auth.user?.realName }}</small>
      </div>
      <div class="metric">
        <span>发送成功</span>
        <strong>{{ countBy('SENT') }}</strong>
        <small>已送达邮箱 / 站内信</small>
      </div>
      <div class="metric">
        <span>发送失败</span>
        <strong>{{ countBy('FAILED') }}</strong>
        <small>由管理员重发</small>
      </div>
      <div class="metric">
        <span>待发送</span>
        <strong>{{ countBy('PENDING') }}</strong>
        <small>进入发送队列</small>
      </div>
    </div>

    <SurfaceCard title="通知列表" icon="bell" flush>
      <div class="filter-bar surface-body">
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
        <div class="filter-bar-spacer" />
      </div>

      <div v-loading="loading" class="notice-list">
        <article v-for="item in items" :key="item.id" class="notice-item">
          <span class="notice-icon" :class="`tone-${tone(item.status)}`">
            <AppIcon :name="iconOf(item.sourceModule)" />
          </span>
          <div class="notice-main">
            <div class="notice-title">
              <strong>{{ item.notificationType }}</strong>
              <StatusTag :status="item.status" />
            </div>
            <p>{{ item.content }}</p>
            <div class="notice-meta">
              <span>{{ moduleLabel(item.sourceModule) }}</span>
              <span>{{ item.businessId }}</span>
              <span>{{ item.channel === 'EMAIL' ? '邮件' : item.channel }}</span>
              <span>{{ fmtDateTime(item.createdAt) }}</span>
            </div>
          </div>
        </article>
        <EmptyState v-if="!loading && !items.length" title="暂无通知" />
      </div>
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { listMyNotifications } from '@/api/d-notify-audit'

const auth = useAuthStore()
const items = ref([])
const total = ref(0)
const loading = ref(false)
const filters = reactive({ sourceModule: '', status: '' })

const modules = { M1: 'M1 自习座位', M2: 'M2 整教室', M3: 'M3 物业报修' }

function moduleLabel(code) {
  return modules[code] || code
}

function iconOf(code) {
  return code === 'M2' ? 'door' : code === 'M3' ? 'wrench' : 'seat'
}

function tone(status) {
  return status === 'FAILED' ? 'red' : status === 'PENDING' ? 'amber' : 'green'
}

function countBy(status) {
  return items.value.filter((item) => item.status === status).length
}

async function load() {
  if (!auth.user?.id) return
  loading.value = true
  try {
    const page = await listMyNotifications({
      receiverId: auth.user.id,
      size: 50,
      ...(filters.sourceModule ? { sourceModule: filters.sourceModule } : {}),
      ...(filters.status ? { status: filters.status } : {}),
    })
    items.value = page.items || []
    total.value = page.total || 0
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.notice-list {
  display: flex;
  flex-direction: column;
}

.notice-item {
  display: flex;
  gap: 14px;
  padding: 18px 22px;
  border-top: 1px solid var(--line);
}

.notice-item:first-child {
  border-top: 0;
}

.notice-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 11px;
}

.tone-green {
  color: var(--brand);
  background: var(--brand-soft);
}

.tone-amber {
  color: #9a6b0c;
  background: rgba(234, 167, 45, 0.16);
}

.tone-red {
  color: var(--danger);
  background: rgba(192, 62, 62, 0.1);
}

.notice-main {
  flex: 1;
  min-width: 0;
}

.notice-title {
  display: flex;
  align-items: center;
  gap: 10px;
}

.notice-main p {
  margin: 6px 0 8px;
  font-size: 13px;
  color: var(--ink-soft);
  line-height: 1.7;
}

.notice-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 11.5px;
  color: var(--ink-faint);
}
</style>
