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
              <el-option v-for="t in startOptions" :key="t" :label="t" :value="t" />
            </el-select>
            <span class="muted">至</span>
            <el-select v-model="end" placeholder="结束时间">
              <el-option v-for="t in endOptions" :key="t" :label="t" :value="t" />
            </el-select>
          </div>
          <p v-if="rangeInvalid" class="range-tip">{{ selectedRoom ? "该日无可预约整点，请切换日期或自习室。" : "请先选择自习室。" }}</p>
        </div>

        <div class="filter-block">
          <div class="filter-label"><span>位置与设施</span></div>
          <el-select v-model="campus" placeholder="全部校区" clearable style="width: 100%">
            <el-option label="全部校区" value="" />
            <el-option v-for="item in campuses" :key="item" :label="item" :value="item" />
          </el-select>
          <div class="time-row mt-8">
            <el-select v-model="building" clearable placeholder="全部楼宇" aria-label="楼宇">
              <el-option v-for="b in buildings" :key="b" :label="b" :value="b" />
            </el-select>
            <el-select v-model="floor" clearable placeholder="全部楼层" aria-label="楼层">
              <el-option v-for="n in floors" :key="n" :label="n + ' 层'" :value="n" />
            </el-select>
          </div>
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
            <span>{{ date }} {{ rangeInvalid ? '无可用时段' : start + '–' + end }}</span>
          </div>
          <p v-if="occupancy === 'failed'" class="range-tip">占用查询失败，请刷新数据后再选座。</p>
          <p v-else-if="occupancy === 'pending'">正在核对座位占用…</p>
          <p v-else-if="occupancy === 'ready' && !loading && !rangeInvalid && roomSeats.length && availableCount(selectedRoom) === 0"
             role="status" class="range-tip">该时段无符合条件的可用座位，请调整筛选条件或更换自习室。</p>
          <p v-if="presetHint">{{ presetHint }}</p>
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
      <div v-if="selectedSeat && selectedRoom">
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
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { getRoom, listRooms, listSeats } from '@/api/d-space'
import { collectPages } from '@/modules/d-space/model'
import { matchesLocation, locationOptions } from '../roomFilters'
import { campusClock, choices, weekday, windows } from '../bookingHours'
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
const clock = ref(campusClock())
const date = ref(clock.value.dates[0])
const start = ref('')
const end = ref('')
const occupancy = ref('idle')

const campus = ref('')
const building = ref('')
const floor = ref(null)
const socketOnly = ref(false)

const TYPE_LABELS = { CLASSROOM: '普通教室', LIBRARY_STUDY: '图书馆自习室', OTHER_STUDY: '其他自习空间' }

const dayOptions = computed(() => clock.value.dates.map((value, i) => ({
  date: value, label: ['今天', '明天', '后天'][i] + ' 周' + '日一二三四五六日'[weekday(value)],
})))

const campuses = computed(() => locationOptions(rooms.value, 'campus'))
const buildings = computed(() => locationOptions(rooms.value.filter(r => matchesLocation(r, campus.value)), 'building'))
const floors = computed(() => locationOptions(rooms.value.filter(r => matchesLocation(r, campus.value, building.value)), 'floor'))
watch(campus, () => { building.value = ''; floor.value = null })
watch(building, () => { floor.value = null })

const selectedRoom = computed(() => filteredRooms.value.find(r => r.id === selectedRoomId.value))
const schedules = computed(() => new Map(filteredRooms.value.map(room => [
  room.id, choices(room.openingTimes, date.value, clock.value),
])))
const schedule = computed(() => schedules.value.get(selectedRoomId.value) || {})
const startOptions = computed(() => Object.keys(schedule.value))
const endOptions = computed(() => schedule.value[start.value] || [])
const rangeInvalid = computed(() => !endOptions.value.includes(end.value))

const filteredRooms = computed(() => rooms.value.filter((room) => {
  if (!matchesLocation(room, campus.value, building.value, floor.value)) return false
  if (socketOnly.value && !(seatsByRoom.value[room.id] || []).some((seat) => seat.hasFixedSocket || seat.hasTrackSocket)) return false
  return true
}))

watch(filteredRooms, list => {
  if (!list.some(r => r.id === selectedRoomId.value)) selectedRoomId.value = list[0]?.id ?? null
})
watch(startOptions, options => {
  if (!options.includes(start.value)) start.value = options[0] || ''
})
watch(endOptions, options => {
  if (!options.includes(end.value)) end.value = options[0] || ''
})
watch([date, start, end, selectedRoomId, socketOnly], () => {
  dialogVisible.value = false
  selectedSeat.value = null
})

function matchingSeats(id) {
  return (seatsByRoom.value[id] || []).filter(s => !socketOnly.value || s.hasFixedSocket || s.hasTrackSocket)
}
const roomSeats = computed(() => matchingSeats(selectedRoomId.value))
const openingText = computed(() => windows(selectedRoom.value?.openingTimes, date.value)
  .map(pair => pair.map(time => time.endsWith(':00') ? time.slice(0, 5) : time).join('–'))
  .join('、') || '当日未开放')

const presetSeat = computed(() => selectedRoomId.value === Number(route.query.roomId)
  ? roomSeats.value.find(s => s.id === Number(route.query.seatId)) : null)
const presetHint = computed(() => {
  if (!route.query.seatId || selectedRoomId.value !== Number(route.query.roomId)) return ''
  const seat = presetSeat.value
  if (!seat || seat.status !== 'NORMAL') return '原座位不可用，请重新选择。'
  if (occupancy.value !== 'ready') return ''
  return seatState(seat) === 'available'
    ? '原座位为 ' + seat.seatNo + '，请先选择新时段，再点击座位确认。'
    : '原座位在该时段已被占用，请选择其他座位或时段。'
})

function occupiedIds(roomId) {
  if (rangeInvalid.value) return []
  return getOccupiedSeatIds({ roomId, date: date.value, start: start.value, end: end.value })
}

let requestId = 0
async function refreshOccupied() {
  const id = ++requestId
  occupancy.value = 'idle'
  if (loading.value || rangeInvalid.value) return
  occupancy.value = 'pending'
  try {
    await refreshOccupiedSeats({ date: date.value, start: start.value, end: end.value })
    if (id === requestId) occupancy.value = 'ready'
  } catch {
    if (id === requestId) occupancy.value = 'failed'
  }
}

watch([date, start, end, loading, rangeInvalid], refreshOccupied, { flush: 'post' })

function seatState(seat) {
  if (loading.value || rangeInvalid.value || occupancy.value !== 'ready' || seat.status !== 'NORMAL') return 'disabled'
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
    'is-selected': (selectedSeat.value || presetSeat.value)?.id === seat.id && state === 'available',
  }
}

function seatCount(room) {
  return matchingSeats(room.id).filter((seat) => seat.status === 'NORMAL').length
}

function availableCount(room) {
  if (!schedules.value.get(room.id)?.[start.value]?.includes(end.value)) return 0
  if (loading.value || occupancy.value !== 'ready') return '—'
  if (isRoomBlocked(room.id, { date: date.value, start: start.value, end: end.value })) return 0
  const occupied = occupiedIds(room.id)
  return matchingSeats(room.id).filter((seat) => seat.status === 'NORMAL' && !occupied.includes(seat.id)).length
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

async function loadAll(initial = false) {
  loading.value = true
  dialogVisible.value = false
  clock.value = campusClock()
  try {
    const list = await collectPages((page, size) => listRooms({ status: 'NORMAL', viewMode: 'PUBLIC', page, size }))
    const results = await Promise.all(list.map(room => Promise.all([
      getRoom(room.id, { viewMode: 'PUBLIC' }),
      collectPages((page, size) => listSeats(room.id, { viewMode: 'PUBLIC', page, size })),
    ])))
    seatsByRoom.value = Object.fromEntries(results.map(([room, seats]) => [room.id, seats]))
    rooms.value = results.map(([room]) => room)
    if (initial) {
      const preset = rooms.value.find(r => r.id === Number(route.query.roomId))
      const first = preset || rooms.value[0]
      selectedRoomId.value = first?.id ?? null
      const dates = clock.value.dates
      date.value = dates.find(day => Object.keys(choices(first?.openingTimes, day, clock.value)).length) || dates[0]
    }
  } catch (error) {
    rooms.value = []
    seatsByRoom.value = {}
    ElMessage.error(error.message || '自习室数据加载失败')
  } finally {
    loading.value = false
  }
}

function reload() {
  return loadAll()
}

async function submitBooking() {
  if (!selectedRoom.value || !selectedSeat.value) return
  const live = choices(selectedRoom.value.openingTimes, date.value, campusClock())
  if (!live[start.value]?.includes(end.value) || seatState(selectedSeat.value) !== 'available') {
    dialogVisible.value = false
    clock.value = campusClock()
    ElMessage.warning('时段或座位已不可用，请重新选择')
    return
  }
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

let timer
onMounted(() => {
  loadAll(true)
  timer = setInterval(() => {
    clock.value = campusClock()
    if (!clock.value.dates.includes(date.value)) date.value = clock.value.dates[0]
  }, 30000)
})
onUnmounted(() => clearInterval(timer))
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
