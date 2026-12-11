<template>
  <div>
    <PageHeader eyebrow="教师工作台" title="教师工作台">
      <template #actions>
        <el-button type="primary" @click="router.push('/classrooms/apply')">
          <AppIcon name="door" />&nbsp;发起教室申请
        </el-button>
      </template>
    </PageHeader>

    <div class="metrics-strip">
      <article class="metric">
        <div class="metric-label"><AppIcon name="clipboard" size="sm" />审批中申请</div>
        <div class="metric-value">{{ pending }} <small>条</small></div>
        <div class="metric-note">含院系与教室两级审批</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="check" size="sm" />已批准</div>
        <div class="metric-value">{{ approved }} <small>条</small></div>
        <div class="metric-note">教室已完成占用确认</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="x" size="sm" />驳回 / 超时</div>
        <div class="metric-value">{{ rejected + expired }} <small>条</small></div>
        <div class="metric-note">可调整时间后重新提交</div>
      </article>
      <article class="metric">
        <div class="metric-label"><AppIcon name="wrench" size="sm" />课堂报修</div>
        <div class="metric-value">{{ repairs }} <small>单</small></div>
        <div class="metric-note">设施故障及时上报</div>
      </article>
    </div>

    <SurfaceCard title="最近申请" icon="clipboard" flush>
      <template #extra>
        <button class="link-button" type="button" @click="router.push('/classrooms/my')">全部申请</button>
      </template>
      <el-table :data="applications.slice(0, 4)" style="width: 100%">
        <el-table-column prop="roomName" label="教室" min-width="150" />
        <el-table-column label="时间" min-width="170">
          <template #default="{ row }">{{ row.date }} {{ row.start }}-{{ row.end }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120">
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
import { listMyApplications } from '@/modules/m2-classroom/service'
import { listMyTickets } from '@/modules/m3-repair/service'

const router = useRouter()
const auth = useAuthStore()
const applications = ref([])
const repairs = ref(0)

const pending = computed(() => applications.value.filter((item) => item.status === 'PENDING_APPROVAL').length)
const approved = computed(() => applications.value.filter((item) => item.status === 'APPROVED').length)
const rejected = computed(() => applications.value.filter((item) => item.status === 'REJECTED').length)
const expired = computed(() => applications.value.filter((item) => item.status === 'EXPIRED').length)

onMounted(async () => {
  const [applicationList, ticketList] = await Promise.all([
    listMyApplications(auth.user.id),
    listMyTickets(auth.user.id),
  ])
  applications.value = applicationList
  repairs.value = ticketList.filter((item) => !['COMPLETED', 'CANCELLED'].includes(item.status)).length
})
</script>

