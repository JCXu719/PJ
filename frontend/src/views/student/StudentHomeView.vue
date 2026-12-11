<template>
  <div>
    <PageHeader eyebrow="学生工作台" :title="greeting">
      <template #actions>
        <el-button type="primary" @click="router.push('/seats')">
          <AppIcon name="search" />&nbsp;查找座位
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <article class="metric">
        <div class="metric-label"><AppIcon name="calendar" size="sm" />有效预约</div>
        <div class="metric-value">{{ bookings.length }} <small>条</small></div>
        <div class="metric-note">{{ pendingCount }} 条待签到</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="shield" size="sm" />预约信用</div>
        <div class="metric-value">{{ credit.score }} <small>分</small></div>
        <div class="metric-note">本周主动取消 {{ credit.weeklyCancels }} 次</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="building" size="sm" />开放自习室</div>
        <div class="metric-value">{{ openRooms }} <small>间</small></div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="wrench" size="sm" />我的报修</div>
        <div class="metric-value">{{ tickets.length }} <small>单</small></div>
        <div class="metric-note">{{ activeTickets }} 单处理中</div>
      </article>
    </div>

    <div class="grid-2">
      <SurfaceCard title="近期预约" icon="calendar" flush>
        <template #extra>
          <button class="link-button" type="button" @click="router.push('/bookings')">查看全部</button>
        </template>
        <el-table :data="bookings.slice(0, 3)" style="width: 100%">
          <el-table-column prop="roomName" label="自习室" min-width="150" />
          <el-table-column label="座位" width="70">
            <template #default="{ row }">{{ row.seatNo }}</template>
          </el-table-column>
          <el-table-column label="时段" min-width="130">
            <template #default="{ row }">{{ row.date }} {{ row.start }}-{{ row.end }}</template>
          </el-table-column>
          <el-table-column label="状态" width="96">
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
        </el-table>
      </SurfaceCard>

      <SurfaceCard title="快捷入口" icon="grid">
        <div class="quick-grid">
          <button type="button" class="quick-action" @click="router.push('/seats')">
            <AppIcon name="seat" />
            <strong>预约座位</strong>
            <span>今天 / 明天 / 后天</span>
          </button>
          <button type="button" class="quick-action" @click="router.push('/bookings')">
            <AppIcon name="check" />
            <strong>签到</strong>
            <span>输入教室签到码</span>
          </button>
          <button type="button" class="quick-action" @click="router.push('/repairs/new')">
            <AppIcon name="wrench" />
            <strong>故障报修</strong>
            <span>设施故障一键上报</span>
          </button>
          <button type="button" class="quick-action" @click="router.push('/notifications')">
            <AppIcon name="bell" />
            <strong>通知消息</strong>
            <span>预约提醒与结果</span>
          </button>
        </div>
      </SurfaceCard>
    </div>

    <SurfaceCard title="最近报修" icon="wrench" class="mt-20" flush>
      <template #extra>
        <button class="link-button" type="button" @click="router.push('/repairs/my')">我的报修</button>
      </template>
      <el-table :data="tickets.slice(0, 3)" style="width: 100%">
        <el-table-column prop="code" label="工单号" width="170" />
        <el-table-column prop="roomName" label="位置" min-width="160" />
        <el-table-column prop="faultType" label="故障类型" width="120" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
      </el-table>
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { listRooms } from '@/api/d-space'
import { getCreditInfo, listBookings } from '@/modules/m1-seat/service'
import { listMyTickets } from '@/modules/m3-repair/service'

const router = useRouter()
const auth = useAuthStore()
const bookings = ref([])
const tickets = ref([])
const credit = ref({ score: 100, weeklyCancels: 0, monthlyNoShows: 0 })
const openRooms = ref(0)

const greeting = computed(() => {
  const hour = new Date().getHours()
  const prefix = hour < 12 ? '上午好' : hour < 18 ? '下午好' : '晚上好'
  return `${prefix}，${auth.user?.realName || '同学'}`
})

const pendingCount = computed(() => bookings.value.filter((item) => item.status === 'PENDING_CHECKIN').length)
const activeTickets = computed(() => tickets.value.filter((item) => !['COMPLETED', 'CANCELLED'].includes(item.status)).length)

onMounted(async () => {
  const [bookingList, creditInfo, ticketList, roomPage] = await Promise.all([
    listBookings(auth.user.id),
    getCreditInfo(auth.user.id),
    listMyTickets(auth.user.id),
    listRooms({ status: 'NORMAL', size: 100, viewMode: 'PUBLIC' }),
  ])
  bookings.value = bookingList.filter((item) => !['COMPLETED', 'CANCELLED', 'NO_SHOW'].includes(item.status))
  credit.value = creditInfo
  tickets.value = ticketList
  openRooms.value = roomPage.total
})
</script>

<style scoped>
.quick-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.quick-action {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.quick-action:hover {
  border-color: var(--brand);
  background: var(--brand-soft);
}

.quick-action .app-icon {
  color: var(--brand);
  margin-bottom: 4px;
}

.quick-action strong {
  font-size: 13.5px;
}

.quick-action span {
  font-size: 11.5px;
  color: var(--ink-faint);
}
</style>
