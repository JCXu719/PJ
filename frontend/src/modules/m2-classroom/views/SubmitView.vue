<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import { createClassroomApplication, listAvailableClassrooms } from '@/api/m2-classroom'

const router = useRouter()
const date = ref('')
const start = ref('09:00')
const end = ref('11:00')
const count = ref(1)
const campus = ref('')
const building = ref('')
const organization = ref('')
const purpose = ref('')
const results = ref(null)
const selected = ref(null)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const hours = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0') + ':00')
const slot = computed(() => ({
  startAt: date.value + 'T' + start.value + ':00+08:00',
  endAt: date.value + 'T' + end.value + ':00+08:00',
}))
let generation = 0
let previous
let requestId

watch([date, start, end, count, campus, building], () => {
  generation++
  selected.value = results.value = null
  loading.value = false
  error.value = ''
})

async function search(page = 1) {
  if (!date.value || !count.value || start.value >= end.value) {
    error.value = '请选择日期、正确的起止时段和人数'
    return
  }
  const current = ++generation
  loading.value = true
  error.value = ''
  selected.value = results.value = null
  try {
    const data = await listAvailableClassrooms({ ...slot.value, minCapacity: count.value,
      campus: campus.value || undefined, building: building.value || undefined, page, size: 10 })
    if (current === generation) results.value = data
  } catch (e) {
    if (current === generation) error.value = e.fieldErrors?.[0]?.message || e.message
  } finally {
    if (current === generation) loading.value = false
  }
}

async function submit() {
  if (saving.value || !selected.value) return
  if (!organization.value || !purpose.value) {
    ElMessage.warning('请填写组织名称和使用用途')
    return
  }
  const body = { ...slot.value, roomId: selected.value.roomId, participantCount: count.value,
    organizationName: organization.value, purpose: purpose.value }
  const signature = JSON.stringify(body)
  if (signature !== previous) {
    requestId = Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, '0')).join('')
    previous = signature
  }
  saving.value = true
  try {
    await createClassroomApplication({ ...body, requestId })
    ElMessage.success('申请已提交，可在我的申请中查看进度')
    await router.push('/classrooms/my')
  } catch (e) {
    ElMessage.error(e.fieldErrors?.[0]?.message || e.message)
    if (e.code === 'M2_ROOM_UNAVAILABLE') await search()
  } finally { saving.value = false }
}
</script>

<template>
  <PageHeader eyebrow="M2 · 整教室预约与审批" title="发起教室申请" />
  <SurfaceCard title="选择教室与时段" icon="door">
    <el-form inline :disabled="saving" @submit.prevent="search()">
      <el-form-item label="日期"><el-date-picker v-model="date" value-format="YYYY-MM-DD" /></el-form-item>
      <el-form-item label="北京时间">
        <el-select v-model="start" style="width:106px">
          <el-option v-for="h in hours.slice(0,-1)" :key="h" :value="h" />
        </el-select>
        <span>至</span>
        <el-select v-model="end" style="width:106px">
          <el-option v-for="h in hours.slice(1)" :key="h" :value="h" :disabled="h <= start" />
        </el-select>
      </el-form-item>
      <el-form-item label="参加人数"><el-input-number v-model="count" :min="1" :precision="0" /></el-form-item>
      <el-form-item label="校区"><el-input v-model.trim="campus" placeholder="全部校区" clearable /></el-form-item>
      <el-form-item label="楼宇"><el-input v-model.trim="building" placeholder="全部楼宇" clearable /></el-form-item>
      <el-form-item><el-button type="primary" native-type="submit" :loading="loading">查询教室</el-button></el-form-item>
    </el-form>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="results">
      <el-table :data="results.items" empty-text="没有符合条件的教室">
        <el-table-column label="教室" prop="name" />
        <el-table-column label="校区" prop="campus" />
        <el-table-column label="楼宇" prop="building" />
        <el-table-column label="容量" prop="capacity" />
        <el-table-column label="操作">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="!row.available || saving" @click="selected = row">
              {{ !row.available ? '不可用' : selected?.roomId === row.roomId ? '已选择' : '选择' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination layout="total, prev, pager, next" :disabled="saving" :current-page="results.page"
        :page-size="10" :total="results.total" @current-change="search" />
      <p>查询结果仅供参考，最终占用须经审批和资源确认。</p>
    </template>
  </SurfaceCard>
  <SurfaceCard v-if="selected" :title="'申请使用 · ' + selected.name" icon="clipboard">
    <el-form label-position="top" :disabled="saving" @submit.prevent="submit">
      <el-form-item label="组织名称" required><el-input v-model.trim="organization" maxlength="100" /></el-form-item>
      <el-form-item label="使用用途" required>
        <el-input v-model.trim="purpose" type="textarea" maxlength="500" show-word-limit />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="saving">提交申请</el-button>
    </el-form>
  </SurfaceCard>
</template>

<style scoped>
span { margin: 0 8px; }
.el-pagination { margin: 16px 0; }
</style>
