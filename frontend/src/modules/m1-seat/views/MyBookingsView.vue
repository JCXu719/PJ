<template>
  <div>
    <PageHeader eyebrow="M1 自习座位预约" title="我的预约">
      <template #actions>
        <ViolationRecords :bookings="bookings" />
        <el-button type="primary" @click="router.push('/seats')">
          <AppIcon name="search" />&nbsp;继续预约
        </el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="credit.restricted"
      type="warning"
      show-icon
      :closable="false"
      class="mb-16"
      :title="`当前暂停新预约权限：${credit.restrictionReason || '触发暂停规则'}${credit.restrictedUntil ? '，预计恢复时间：' + fmtDateTime(credit.restrictedUntil) : ''}（已有有效预约仍可正常签到）`"
    />

    <div class="metrics-strip">
      <article class="metric">
        <div class="metric-label"><AppIcon name="calendar" size="sm" />待签到</div>
        <div class="metric-value">{{ pendingCount }} <small>条</small></div>
        <div class="metric-note">请在开始后 15 分钟内签到</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="shield" size="sm" />预约信用</div>
        <div class="metric-value">{{ credit.score }} <small>分</small></div>
        <div class="metric-note">自然周主动取消 {{ credit.weeklyCancels }} / 3 次</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="alert" size="sm" />未签到违约</div>
        <div class="metric-value">{{ credit.monthlyNoShows }} <small>次</small></div>
        <div class="metric-note">自然月第 3 次暂停预约 7 天</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="clock" size="sm" />历史记录</div>
        <div class="metric-value">{{ historyCount }} <small>条</small></div>
        <div class="metric-note">已结束预约长期保留</div>
      </article>
    </div>

    <SurfaceCard title="预约列表" icon="calendar" flush>
      <template #extra>
        <el-select v-model="statusFilter" placeholder="全部状态" clearable size="small" style="width: 140px">
          <el-option label="全部状态" value="" />
          <el-option label="待签到" value="PENDING_CHECKIN" />
          <el-option label="已签到" value="CHECKED_IN" />
          <el-option label="已完成" value="COMPLETED" />
          <el-option label="已取消" value="CANCELLED" />
          <el-option label="未签到取消" value="NO_SHOW" />
        </el-select>
      </template>

      <el-table v-loading="loading" :data="filteredBookings" style="width: 100%">
        <el-table-column label="自习室 / 座位" min-width="200">
          <template #default="{ row }">
            <strong>{{ row.roomName }}</strong>
            <p class="text-xs faint mt-8">{{ row.building }} · 座位 {{ row.seatNo }}</p>
          </template>
        </el-table-column>
        <el-table-column label="预约时段" min-width="190">
          <template #default="{ row }">
            <div class="tabular">{{ row.date }}</div>
            <div class="text-xs muted mt-8">{{ row.start }} - {{ row.end }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" :label="row.status === 'NO_SHOW' ? '未签到取消' : ''" /></template>
        </el-table-column>
        <el-table-column label="补充信息" min-width="180">
          <template #default="{ row }">
            <span v-if="row.checkinAt" class="text-xs muted">签到于 {{ fmtDateTime(row.checkinAt) }}</span>
            <span v-else-if="row.cancelReason" class="text-xs muted">{{ row.cancelReason }}</span>
            <span v-else class="text-xs faint">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <template v-if="row.status === 'PENDING_CHECKIN'">
                <el-button size="small" type="primary" @click="openCheckin(row)">签到</el-button>
                <el-button size="small" @click="cancel(row)">取消</el-button>
              </template>
              <el-button v-else-if="['COMPLETED', 'CANCELLED', 'NO_SHOW'].includes(row.status)" size="small" @click="rebook(row)">
                再次预约
              </el-button>
              <span v-else class="text-xs faint">已签到</span>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <EmptyState v-if="!loading && !filteredBookings.length" text="暂无符合条件的预约记录" icon="calendar" />
    </SurfaceCard>

    <el-dialog v-model="checkinVisible" title="预约签到" width="420px">
      <div v-if="activeBooking">
        <p class="text-sm muted">预约：{{ activeBooking.roomName }} · 座位 {{ activeBooking.seatNo }}</p>
        <p class="text-sm muted mt-8">时段：{{ activeBooking.date }} {{ activeBooking.start }} - {{ activeBooking.end }}</p>
        <el-form class="mt-16" @submit.prevent>
          <el-form-item label="教室签到码">
            <el-input v-model="checkinCode" maxlength="6" placeholder="请输入教室屏幕上的 6 位数字" />
          </el-form-item>
        </el-form>
        <p v-if="isMock" class="code-hint">演示签到码：<strong>{{ demoCode }}</strong></p>
        <p v-else class="code-hint">请查看自习室大屏展示的当前小时 6 位数字签到码并输入</p>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="checkinVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitCheckin">确认签到</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import ViolationRecords from './ViolationRecords.vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import {
  cancelBooking,
  checkinBooking,
  getCheckinCode,
  getCreditInfo,
  listBookings,
  refreshCheckinCode,
} from '@/modules/m1-seat/service'

const router = useRouter()
const auth = useAuthStore()
const isMock = import.meta.env.VITE_USE_MOCK !== 'false'
const bookings = ref([])
const credit = ref({ score: 100, weeklyCancels: 0, monthlyNoShows: 0 })
const statusFilter = ref('')
const loading = ref(false)
const checkinVisible = ref(false)
const activeBooking = ref(null)
const checkinCode = ref('')
const submitting = ref(false)

const pendingCount = computed(() => bookings.value.filter((item) => item.status === 'PENDING_CHECKIN').length)
const historyCount = computed(() => bookings.value.filter((item) => ['COMPLETED', 'CANCELLED', 'NO_SHOW'].includes(item.status)).length)
const demoCode = computed(() => (activeBooking.value ? getCheckinCode(activeBooking.value.roomId) : '------'))
const filteredBookings = computed(() => bookings.value.filter((item) => !statusFilter.value || item.status === statusFilter.value))

async function load() {
  loading.value = true
  try {
    bookings.value = await listBookings(auth.user.id)
    credit.value = await getCreditInfo(auth.user.id)
  } catch (error) {
    ElMessage.error(error.message || '预约记录加载失败')
  } finally {
    loading.value = false
  }
}

async function openCheckin(booking) {
  activeBooking.value = booking
  checkinCode.value = ''
  checkinVisible.value = true
  if (!isMock) return
  try {
    await refreshCheckinCode(booking.roomId)
  } catch {
    // Mock 演示环境下读取失败不阻塞弹窗
  }
}

async function submitCheckin() {
  submitting.value = true
  try {
    await checkinBooking(activeBooking.value.id, checkinCode.value)
    ElMessage.success('签到成功，祝学习顺利')
    checkinVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error.message || '签到失败')
  } finally {
    submitting.value = false
  }
}

async function cancel(booking) {
  try {
    const { value } = await ElMessageBox.prompt('请输入取消原因（自然周第 3 次主动取消将暂停预约权限 24 小时）', '取消预约', {
      inputPlaceholder: '例如：课程临时调整',
      confirmButtonText: '确认取消',
      cancelButtonText: '保留预约',
    })
    await cancelBooking(booking.id, value || '学生主动取消')
    ElMessage.success('预约已取消，座位占用已释放')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '取消失败')
  }
}

function rebook(booking) {
  router.push({ path: '/seats', query: { roomId: booking.roomId, seatId: booking.seatId } })
}

onMounted(load)
</script>

<style scoped>
.code-hint {
  font-size: 12px;
  line-height: 1.7;
  color: var(--ink-faint);
}

.code-hint strong {
  color: var(--brand);
}
</style>
