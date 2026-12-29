<template>
  <div>
    <PageHeader eyebrow="M1 自习座位预约" title="教室签到码" />

    <div class="grid-2">
      <SurfaceCard title="当前签到码" icon="key">
        <template #extra>
          <StatusTag status="NORMAL" label="每小时刷新" />
        </template>

        <div class="code-panel">
          <p class="code-context">{{ room?.roomName || '请选择教室' }}</p>
          <p class="text-sm muted">{{ displayDate }} · {{ currentHour }}:00 - {{ nextHour }}:00 有效</p>
          <div class="checkin-code mt-20">
            <span v-for="(char, index) in code" :key="index">{{ char }}</span>
          </div>
          <p v-if="errorText" role="alert" class="text-sm">{{ errorText }}，稍后自动重试。</p>
          <p class="countdown">距离本小时结束：<strong>{{ countdown }}</strong></p>
        </div>
      </SurfaceCard>

      <SurfaceCard title="选择教室" icon="building">
        <el-select v-model="roomId" placeholder="选择教室" style="width: 100%">
          <el-option v-for="room in rooms" :key="room.id" :label="`${room.roomName}（${room.building} ${room.floor}F）`" :value="room.id" />
        </el-select>

        <dl class="detail-grid mt-20">
          <div><dt>教室编号</dt><dd>{{ room?.roomCode || '—' }}</dd></div>
          <div><dt>所在位置</dt><dd>{{ room ? `${room.campus} · ${room.building} ${room.floor}F` : '—' }}</dd></div>
          <div><dt>座位数</dt><dd>{{ room?.capacity || '—' }}</dd></div>
          <div><dt>基础状态</dt><dd><StatusTag v-if="room" :status="room.status" /></dd></div>
        </dl>
      </SurfaceCard>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import { listRooms } from '@/api/d-space'
import { collectPages } from '@/modules/d-space/model'
import { campusClock, weekday } from '../bookingHours'
import { getCheckinCode, refreshCheckinCode } from '@/modules/m1-seat/service'

const rooms = ref([])
const roomId = ref(null)
const now = ref(new Date())
const code = ref('------')
let timer = null
const errorText = ref('')
let version = 0

const room = computed(() => rooms.value.find((item) => item.id === roomId.value) || null)
const clock = computed(() => campusClock(now.value))
const day = computed(() => clock.value.dates[0])
const displayDate = computed(() => day.value + ' 周' + '日一二三四五六日'[weekday(day.value)])
const currentHour = computed(() => clock.value.time.slice(0, 2))
const nextHour = computed(() => String((Number(currentHour.value) + 1) % 24).padStart(2, '0'))
const countdown = computed(() => clock.value.time.slice(3).split(':')
  .map(part => String(59 - Number(part)).padStart(2, '0')).join(':'))

async function refreshCode() {
  const request = ++version
  const id = roomId.value
  const at = now.value
  code.value = '------'
  errorText.value = ''
  if (!id) return
  try {
    await refreshCheckinCode(id, at)
    if (request === version) code.value = getCheckinCode(id, at)
  } catch (error) {
    if (request === version) errorText.value = error.message || '签到码加载失败'
  }
}

watch([roomId, day, currentHour], refreshCode)
onMounted(async () => {
  timer = setInterval(() => {
    now.value = new Date()
    if (errorText.value && now.value.getSeconds() % 15 === 0) refreshCode()
  }, 1000)
  try {
    rooms.value = await collectPages((page, size) => listRooms({ viewMode: 'ADMIN', status: 'NORMAL', page, size }))
    roomId.value = rooms.value[0]?.id || null
  } catch (error) {
    ElMessage.error(error.message || '教室数据加载失败')
  }
})

onBeforeUnmount(() => {
  clearInterval(timer)
  version++
})
</script>

<style scoped>
.code-panel {
  padding: 8px 0;
  text-align: center;
}

.code-context {
  font-size: 20px;
  font-weight: 800;
}

.countdown {
  margin-top: 18px;
  font-size: 13px;
  color: var(--ink-soft);
}

.countdown strong {
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

</style>
