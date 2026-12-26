<template>
  <div>
    <PageHeader eyebrow="M1 自习座位预约 · 运营" title="座位运营统计">
      <template #actions>
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          :clearable="false"
        />
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <article class="metric">
        <div class="metric-label"><AppIcon name="calendar" size="sm" />预约总数</div>
        <div class="metric-value">{{ summary.total }} <small>条</small></div>
        <div class="metric-note">所选日期范围内</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="check" size="sm" />签到率</div>
        <div class="metric-value">{{ summary.checkinRate }} <small>%</small></div>
        <div class="metric-note">已签到 / 预约总数</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="x" size="sm" />取消</div>
        <div class="metric-value">{{ summary.cancelled }} <small>条</small></div>
        <div class="metric-note">学生主动取消与管理员取消</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="alert" size="sm" />未签到违约</div>
        <div class="metric-value">{{ summary.noShow }} <small>条</small></div>
        <div class="metric-note">超时未签到自动记录</div>
      </article>
    </div>

    <SurfaceCard title="自习室维度统计" icon="chart" flush>
      <template #extra>
        <span class="text-xs faint">{{ range[0] }} 至 {{ range[1] }}</span>
      </template>
      <el-table :data="rows" style="width: 100%">
        <el-table-column prop="roomName" label="自习室" min-width="200" />
        <el-table-column prop="total" label="预约数" width="100" />
        <el-table-column prop="checkedIn" label="签到 / 完成" width="120" />
        <el-table-column prop="cancelled" label="取消" width="90" />
        <el-table-column prop="noShow" label="违约" width="90" />
        <el-table-column label="签到率" width="160">
          <template #default="{ row }">
            <el-progress :percentage="row.checkinRate" :stroke-width="8" :color="'#155f4b'" />
          </template>
        </el-table-column>
      </el-table>
      <EmptyState v-if="!rows.length" text="所选日期范围内暂无预约数据" icon="chart" />
    </SurfaceCard>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { todayAt } from '@/utils/date'
import { getStats, listAllBookings } from '@/modules/m1-seat/service'

const range = ref([todayAt(-6), todayAt(0)])
const bookings = ref([])
const statsRows = ref([])

const summary = computed(() => {
  const total = statsRows.value.reduce((sum, row) => sum + row.total, 0)
  const checkedIn = statsRows.value.reduce((sum, row) => sum + row.checkedIn, 0)
  return {
    total,
    cancelled: statsRows.value.reduce((sum, row) => sum + row.cancelled, 0),
    noShow: statsRows.value.reduce((sum, row) => sum + row.noShow, 0),
    checkinRate: total ? Math.round((checkedIn / total) * 100) : 0,
  }
})

const rows = computed(() => statsRows.value)

async function load() {
  try {
    const [from, to] = range.value
    if (import.meta.env.VITE_USE_MOCK === 'false') {
      statsRows.value = await getStats(null, [from, to])
      return
    }
    bookings.value = await listAllBookings()
    const inRange = bookings.value.filter((item) => item.date >= from && item.date <= to)
    statsRows.value = await getStats(inRange, [from, to])
  } catch (error) {
    ElMessage.error(error.message || '统计数据加载失败')
  }
}

watch(range, load)
onMounted(load)
</script>
