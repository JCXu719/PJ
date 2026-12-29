<template>
  <div>
    <PageHeader eyebrow="M1 自习座位预约 · 管理" title="预约管理">
      <template #actions>
        <ViolationRecords admin :bookings="bookings" @refresh="load" />
      </template>
    </PageHeader>

    <SurfaceCard title="预约查询" icon="clipboard" flush>
      <template #extra>
        <span class="text-xs faint">当前共 {{ filtered.length }} 条</span>
      </template>

      <div class="filter-bar surface-body">
        <el-select v-model="roomId" placeholder="全部自习室" clearable>
          <el-option v-for="room in rooms" :key="room.id" :label="room.roomName" :value="room.id" />
        </el-select>
        <el-select v-model="status" placeholder="全部状态" clearable>
          <el-option label="待签到" value="PENDING_CHECKIN" />
          <el-option label="已签到" value="CHECKED_IN" />
          <el-option label="已完成" value="COMPLETED" />
          <el-option label="已取消" value="CANCELLED" />
          <el-option label="未签到取消" value="NO_SHOW" />
        </el-select>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD" placeholder="全部日期" clearable />
        <div class="filter-bar-spacer" />
        <el-button @click="load" :loading="loading">刷新</el-button>
      </div>

      <el-table v-loading="loading" :data="filtered" style="width: 100%">
        <el-table-column prop="code" label="预约号" width="170" />
        <el-table-column label="学生" width="100">
          <template #default="{ row }">{{ row.userName }}</template>
        </el-table-column>
        <el-table-column prop="roomName" label="自习室" min-width="160" />
        <el-table-column prop="seatNo" label="座位" width="70" />
        <el-table-column label="时段" min-width="170">
          <template #default="{ row }">{{ row.date }} {{ row.start }}-{{ row.end }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }"><StatusTag :status="row.status" :label="row.status === 'NO_SHOW' ? '未签到取消' : ''" /></template>
        </el-table-column>
        <el-table-column label="签到时间" width="170">
          <template #default="{ row }">{{ row.checkinAt ? fmtDateTime(row.checkinAt) : '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="['PENDING_CHECKIN', 'CHECKED_IN'].includes(row.status)"
              size="small"
              @click="cancel(row)"
            >代为取消</el-button>
            <span v-else class="text-xs faint">—</span>
          </template>
        </el-table-column>
      </el-table>
      <EmptyState v-if="!loading && !filtered.length" text="没有符合条件的预约" />
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ViolationRecords from './ViolationRecords.vue'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import { fmtDateTime } from '@/utils/date'
import { listRooms } from '@/api/d-space'
import { collectPages, hasGlobalAccess } from '@/modules/d-space/model'
import { cancelByAdmin, listAllBookings } from '@/modules/m1-seat/service'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const rooms = ref([])
const bookings = ref([])
const roomId = ref(null)
const status = ref('')
const date = ref('')
const loading = ref(false)

const filtered = computed(() => bookings.value.filter((item) =>
  (!roomId.value || item.roomId === Number(roomId.value)) &&
  (!status.value || item.status === status.value) &&
  (!date.value || item.date === date.value),
))

async function load() {
  loading.value = true
  try {
    bookings.value = await listAllBookings()
    // D-Space 的 ADMIN 接口不接受 GLOBAL / DEPARTMENT 教室管理员。
    // 仅用已授权预约构造筛选项，也能保留历史预约对应的空间。
    if (!hasGlobalAccess(auth.user?.roles)) {
      rooms.value = Array.from(new Map(bookings.value.map(b =>
        [b.roomId, { id: b.roomId, roomName: b.roomName }],
      )).values())
    } else if (!rooms.value.length) {
      rooms.value = await collectPages((page, size) => listRooms({ viewMode: 'ADMIN', page, size }))
    }
  } catch (error) {
    ElMessage.error(error.message || '预约数据加载失败')
  } finally {
    loading.value = false
  }
}

async function cancel(booking) {
  try {
    const { value } = await ElMessageBox.prompt('请填写取消原因，系统将通知学生；管理员取消不计入学生违约或主动取消次数。', '代为取消预约', {
      inputPlaceholder: '例如：教室临时检修',
      confirmButtonText: '确认取消',
      cancelButtonText: '返回',
    })
    if (!value?.trim()) {
      ElMessage.warning('必须填写取消原因')
      return
    }
    await cancelByAdmin(booking.id, value.trim())
    ElMessage.success('预约已取消，通知发送结果请以通知记录为准')
    await load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '取消失败')
  }
}

onMounted(load)
</script>
