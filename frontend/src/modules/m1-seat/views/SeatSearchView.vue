<template>
  <div>
    <PageHeader eyebrow="M1 自习座位预约" title="查找与预约座位">
      <template #actions>
        <el-button :loading="loading" @click="reload">
          <AppIcon name="refresh" />&nbsp;刷新数据
        </el-button>
      </template>
    </PageHeader>

    <div class="grid-2 seat-layout">
      <SurfaceCard title="查找自习室" icon="sliders">
        <template #extra>
          <StatusTag status="NORMAL" label="今日开放" />
        </template>

        <div class="filter-block">
          <div class="filter-label"><span>预约日期</span><span>可预约 3 天</span></div>
          <el-radio-group v-model="date" size="default">
            <el-radio-button v-for="day in dayOptions" :key="day.date" :value="day.date">
              {{ day.label }}
            </el-radio-button>
          </el-radio-group>
        </div>

        <div class="filter-block">
          <div class="filter-label"><span>使用时段</span><span>整点预约，单次不超过 4 小时</span></div>
          <div class="time-row">
            <el-select v-model="start" placeholder="开始时间">
              <el-option v-for="t in START_OPTIONS" :key="t" :label="t" :value="t" />
            </el-select>
            <span class="muted">至</span>
            <el-select v-model="end" placeholder="结束时间">
              <el-option v-for="t in END_OPTIONS" :key="t" :label="t" :value="t" />
            </el-select>
          </div>
          <p v-if="rangeInvalid" class="range-tip">结束时间需晚于开始时间，且单次时长不超过 4 小时。</p>
        </div>

        <div class="filter-block">
          <div class="filter-label"><span>校区与设施</span></div>
          <el-select v-model="campus" placeholder="全部校区" clearable style="width: 100%">
            <el-option label="全部校区" value="" />
            <el-option v-for="item in campuses" :key="item" :label="item" :value="item" />
          </el-select>
          <el-checkbox v-model="socketOnly" class="socket-check">仅看带插座座位</el-checkbox>
        </div>

        <div class="room-list mt-16">
          <button
            v-for="room in filteredRooms"
            :key="room.id"
            type="button"
            class="room-option"
            :class="{ 'is-active': room.id === selectedRoomId }"
            @click="selectedRoomId = room.id"
          >
            <span>
              <strong>{{ room.roomName }}</strong>
              <p>{{ room.building }} · {{ room.floor }}F · {{ roomTypeLabel(room.roomType) }}</p>
            </span>
            <span class="availability">{{ availableCount(room) }}<small>/{{ seatCount(room) }} 可选</small></span>
          </button>
          <EmptyState v-if="!filteredRooms.length" text="没有符合筛选条件的自习室" />
        </div>
      </SurfaceCard>

      <SurfaceCard :title="selectedRoom ? `${selectedRoom.roomName} · 座位图` : '座位图'" icon="seat">
        <template #extra>
          <div class="legend">
            <span><i class="dot available" />可选</span>
            <span><i class="dot occupied" />已占用</span>
            <span><i class="dot disabled" />不可用</span>
          </div>
        </template>

        <template v-if="selectedRoom">
          <div class="seat-summary">
            <span>开放时间 {{ openingText }}</span>
            <span>{{ date }} {{ start }}-{{ end }}</span>
          </div>
          <div class="seat-map">
            <button
              v-for="seat in roomSeats"
              :key="seat.id"
              type="button"
              class="seat"
              :class="seatClass(seat)"
              :disabled="seatState(seat) !== 'available'"
              @click="selectSeat(seat)"
            >
              <span v-if="seat.hasFixedSocket || seat.hasTrackSocket" class="socket">⚡</span>
              <strong>{{ seat.seatNo }}</strong>
              <span>{{ seat.hasFixedSocket ? '固定插座' : seat.hasTrackSocket ? '导轨插座' : '普通' }}</span>
            </button>
          </div>
          <EmptyState v-if="!roomSeats.length" text="该自习室暂无座位数据" />
        </template>
        <EmptyState v-else text="请选择左侧自习室" icon="building" />
      </SurfaceCard>
    </div>

    <el-dialog v-model="dialogVisible" title="确认预约" width="440px">
      <div v-if="selectedSeat">
        <dl class="detail-grid">
          <div><dt>自习室</dt><dd>{{ selectedRoom.roomName }}</dd></div>
          <div><dt>座位编号</dt><dd>{{ selectedSeat.seatNo }}</dd></div>
          <div><dt>预约日期</dt><dd>{{ date }}</dd></div>
          <div><dt>使用时段</dt><dd>{{ start }} - {{ end }}</dd></div>
          <div><dt>座位设施</dt><dd>{{ socketText(selectedSeat) }}</dd></div>
          <div><dt>签到方式</dt><dd>教室屏幕签到码</dd></div>
        </dl>
        <p class="dialog-tip">开始后 15 分钟未签到将记录违约。</p>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" :disabled="rangeInvalid" @click="submitBooking">确认预约</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { listRooms, listSeats } from '@/api/d-space'
import { collectPages } from '@/modules/d-space/model'
import { todayAt, timeOptions, weekdayLabel } from '@/utils/date'
import { createBooking, getOccupiedSeatIds, isRoomBlocked, refreshOccupiedSeats } from '@/modules/m1-seat/service'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const loading = ref(false)
const submitting = ref(false)
const rooms = ref([])
const seatsByRoom = ref({})
const selectedRoomId = ref(null)
const selectedSeat = ref(null)
const dialogVisible = ref(false)
const date = ref(todayAt(0))
const start = ref('09:00')
const end = ref('11:00')
const campus = ref('')
const socketOnly = ref(false)

const START_OPTIONS = timeOptions(7, 21)
const END_OPTIONS = timeOptions(8, 22)
const TYPE_LABELS = { CLASSROOM: '普通教室', LIBRARY_STUDY: '图书馆自习室', OTHER_STUDY: '其他自习空间' }

const dayOptions = computed(() => [0, 1, 2].map((offset) => {
  const value = todayAt(offset)
  const label = offset === 0 ? '今天' : offset === 1 ? '明天' : '后天'
  return { date: value, label: `${label} ${weekdayLabel(value)}` }
}))

const campuses = computed(() => [...new Set(rooms.value.map((room) => room.campus))])

const rangeInvalid = computed(() => {
  if (!start.value || !end.value) return true
  const hours = Number(end.value.slice(0, 2)) - Number(start.value.slice(0, 2))
  return hours <= 0 || hours > 4
})

const selectedRoom = computed(() => rooms.value.find((room) => room.id === selectedRoomId.value) || null)

const filteredRooms = computed(() => rooms.value.filter((room) => {
  if (campus.value && room.campus !== campus.value) return false
  if (socketOnly.value && !(seatsByRoom.value[room.id] || []).some((seat) => seat.hasFixedSocket || seat.hasTrackSocket)) return false
  return true
}))

const roomSeats = computed(() => seatsByRoom.value[selectedRoomId.value] || [])

const openingText = computed(() => {
  const room = selectedRoom.value
  return room?.openingTimes?.length ? '07:00 - 22:00（以 D 空间主数据为准）' : '07:00 - 22:00'
})

function occupiedIds(roomId) {
  if (rangeInvalid.value) return []
  return getOccupiedSeatIds({ roomId, date: date.value, start: start.value, end: end.value })
}

async function refreshOccupied() {
  if (rangeInvalid.value || !rooms.value.length) return
  await refreshOccupiedSeats({ date: date.value, start: start.value, end: end.value }).catch(() => null)
}

watch([date, start, end], refreshOccupied)

function seatState(seat) {
  if (seat.status !== 'NORMAL') return 'disabled'
  if (isRoomBlocked(seat.roomId, { date: date.value, start: start.value, end: end.value })) return 'occupied'
  if (occupiedIds(seat.roomId).includes(seat.id)) return 'occupied'
  if (socketOnly.value && !(seat.hasFixedSocket || seat.hasTrackSocket)) return 'hidden'
  return 'available'
}

function seatClass(seat) {
  const state = seatState(seat)
  return {
    'is-occupied': state === 'occupied',
    'is-disabled': state === 'disabled',
    'is-selected': selectedSeat.value?.id === seat.id,
  }
}

function seatCount(room) {
  return (seatsByRoom.value[room.id] || []).filter((seat) => seat.status === 'NORMAL').length
}

function availableCount(room) {
  if (isRoomBlocked(room.id, { date: date.value, start: start.value, end: end.value })) return 0
  const occupied = occupiedIds(room.id)
  return (seatsByRoom.value[room.id] || []).filter((seat) => seat.status === 'NORMAL' && !occupied.includes(seat.id)).length
}

function roomTypeLabel(type) {
  return TYPE_LABELS[type] || type
}

function socketText(seat) {
  if (seat.hasFixedSocket && seat.hasTrackSocket) return '固定插座 + 导轨插座'
  if (seat.hasFixedSocket) return '固定插座'
  if (seat.hasTrackSocket) return '移动导轨插座'
  return '无插座'
}

function selectSeat(seat) {
  selectedSeat.value = seat
  dialogVisible.value = true
}

async function loadAll() {
  loading.value = true
  try {
    rooms.value = await collectPages((page, size) => listRooms({ status: 'NORMAL', viewMode: 'PUBLIC', page, size }))
    const seatLists = await Promise.all(
      rooms.value.map((room) => collectPages((page, size) => listSeats(room.id, { viewMode: 'PUBLIC', page, size }))),
    )
    const map = {}
    rooms.value.forEach((room, index) => {
      map[room.id] = seatLists[index]
    })
    seatsByRoom.value = map
    if (!rooms.value.some((room) => room.id === selectedRoomId.value)) {
      selectedRoomId.value = rooms.value[0]?.id || null
    }
    await refreshOccupied()
    const presetRoom = Number(route.query.roomId)
    const presetSeat = Number(route.query.seatId)
    if (presetRoom && rooms.value.some((room) => room.id === presetRoom)) {
      selectedRoomId.value = presetRoom
      const seat = (map[presetRoom] || []).find((item) => item.id === presetSeat)
      if (seat) {
        selectedSeat.value = seat
        dialogVisible.value = true
      }
    }
  } catch (error) {
    ElMessage.error(error.message || '自习室数据加载失败')
  } finally {
    loading.value = false
  }
}

async function reload() {
  await loadAll()
  ElMessage.success('已刷新自习室与座位数据')
}

async function submitBooking() {
  if (!selectedRoom.value || !selectedSeat.value) return
  submitting.value = true
  try {
    const booking = await createBooking({
      userId: auth.user.id,
      userName: auth.user.realName,
      roomId: selectedRoom.value.id,
      roomName: selectedRoom.value.roomName,
      building: selectedRoom.value.building,
      seatId: selectedSeat.value.id,
      seatNo: selectedSeat.value.seatNo,
      date: date.value,
      start: start.value,
      end: end.value,
    })
    dialogVisible.value = false
    ElMessage.success(`预约成功：${booking.code}`)
    router.push('/bookings')
  } catch (error) {
    ElMessage.error(error.message || '预约失败')
  } finally {
    submitting.value = false
  }
}

onMounted(loadAll)
</script>

<style scoped>
.seat-layout {
  grid-template-columns: minmax(320px, 0.85fr) minmax(0, 1.15fr);
}

.filter-block + .filter-block {
  margin-top: 18px;
}

.filter-label {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--ink-soft);
}

.filter-label span:last-child {
  font-weight: 400;
  color: var(--ink-faint);
}

.time-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.time-row .el-select {
  flex: 1;
}

.range-tip {
  margin-top: 8px;
  font-size: 12px;
  color: var(--danger);
}

.socket-check {
  margin-top: 10px;
}

.seat-summary {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 14px;
  font-size: 12px;
  color: var(--ink-faint);
}

.legend {
  display: flex;
  gap: 12px;
  font-size: 11.5px;
}

.legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  border: 1px solid var(--line-strong);
  background: #fff;
}

.dot.occupied { background: #f6f3ef; }
.dot.disabled { background: #eceee9; }

.dialog-tip {
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--ink-faint);
}

@media (max-width: 1080px) {
  .seat-layout {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
