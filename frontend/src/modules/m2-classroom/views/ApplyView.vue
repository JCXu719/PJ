<template>
  <div>
    <PageHeader eyebrow="M2 · 整教室预约与审批" title="教室使用申请" />

    <div class="apply-grid">
      <SurfaceCard title="申请信息" icon="door">
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
          <div class="form-grid">
            <el-form-item label="使用教室" prop="roomId">
              <el-select v-model="form.roomId" placeholder="选择教学楼教室" filterable style="width: 100%" @change="onRoomChange">
                <el-option
                  v-for="room in rooms"
                  :key="room.id"
                  :label="`${room.roomName} · ${room.capacity} 座`"
                  :value="room.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="使用日期" prop="date">
              <el-date-picker
                v-model="form.date"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择日期"
                :disabled-date="disablePast"
                style="width: 100%"
              />
            </el-form-item>
            <el-form-item label="开始时间" prop="start">
              <el-select v-model="form.start" style="width: 100%">
                <el-option v-for="time in timeOptions(8, 21)" :key="time" :label="time" :value="time" />
              </el-select>
            </el-form-item>
            <el-form-item label="结束时间" prop="end">
              <el-select v-model="form.end" style="width: 100%">
                <el-option v-for="time in timeOptions(9, 22)" :key="time" :label="time" :value="time" />
              </el-select>
            </el-form-item>
            <el-form-item label="使用人数" prop="headcount">
              <el-input-number v-model="form.headcount" :min="1" :max="selectedRoom?.capacity || 200" style="width: 100%" />
            </el-form-item>
            <el-form-item label="使用单位">
              <el-input v-model="form.organization" />
            </el-form-item>
          </div>
          <el-form-item label="使用用途" prop="purpose">
            <el-input v-model="form.purpose" type="textarea" :rows="4" maxlength="200" show-word-limit placeholder="例如：软件过程管理课程研讨，需投影和分组讨论" />
          </el-form-item>
          <el-checkbox v-model="confirmed">我已确认该时段无课程或会议冲突</el-checkbox>
          <div class="inline-actions mt-20">
            <el-button type="primary" size="large" :loading="submitting" :disabled="!confirmed" @click="submit">提交申请</el-button>
            <el-button size="large" @click="reset">重置</el-button>
          </div>
        </el-form>
      </SurfaceCard>

      <div class="apply-side">
        <SurfaceCard title="审批流程预览" icon="check">
          <template v-if="selectedRoom">
            <p class="text-sm muted">审批时限 {{ flow.deadlineHours }} 小时</p>
            <el-steps direction="vertical" :active="0" class="flow-steps">
              <el-step title="提交申请" />
              <el-step v-for="(step, index) in flow.steps" :key="index" :title="step" />
              <el-step title="占用与通知" />
            </el-steps>
          </template>
          <p v-else class="text-sm faint">选择教室后展示审批规则。</p>
        </SurfaceCard>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import { listRooms } from '@/api/d-space'
import { useAuthStore } from '@/stores/auth'
import { createApplication, flowPreview, refreshFlowPreview } from '../service.mock'
import { todayAt, timeOptions } from '@/utils/date'

const router = useRouter()
const auth = useAuthStore()
const formRef = ref()
const rooms = ref([])
const submitting = ref(false)
const confirmed = ref(false)

const form = reactive({
  roomId: null,
  date: todayAt(1),
  start: '14:00',
  end: '16:00',
  headcount: 30,
  organization: auth.user?.department?.departmentName || '',
  purpose: '',
})

const rules = {
  roomId: [{ required: true, message: '请选择教室', trigger: 'change' }],
  date: [{ required: true, message: '请选择日期', trigger: 'change' }],
  start: [{ required: true, message: '请选择开始时间', trigger: 'change' }],
  end: [{ required: true, message: '请选择结束时间', trigger: 'change' }],
  headcount: [{ required: true, message: '请填写使用人数', trigger: 'blur' }],
  purpose: [{ required: true, message: '请填写使用用途', trigger: 'blur' }],
}

const selectedRoom = computed(() => rooms.value.find((room) => room.id === form.roomId) || null)
const flow = computed(() => flowPreview(auth.user?.department?.departmentName))

function disablePast(date) {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() < today.getTime()
}

function onRoomChange() {
  if (selectedRoom.value) {
    form.headcount = Math.min(form.headcount, selectedRoom.value.capacity)
  }
}

async function loadRooms() {
  try {
    const page = await listRooms({ roomType: 'CLASSROOM', status: 'NORMAL', size: 50 })
    rooms.value = page.items || []
  } catch (error) {
    ElMessage.error(error.message || '教室列表加载失败')
  }
}

function reset() {
  formRef.value?.resetFields()
  confirmed.value = false
}

async function submit() {
  await formRef.value?.validate()
  if (form.end <= form.start) {
    ElMessage.warning('结束时间必须晚于开始时间')
    return
  }
  submitting.value = true
  try {
    const application = await createApplication({
      ...form,
      roomName: selectedRoom.value.roomName,
      capacity: selectedRoom.value.capacity,
      applicantId: auth.user.id,
      applicantName: auth.user.realName,
      departmentName: auth.user.department?.departmentName || '全校',
    })
    ElMessage.success(`申请 ${application.code} 已提交，等待审批`)
    router.push('/classrooms/my')
  } catch (error) {
    ElMessage.error(error.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadRooms()
  refreshFlowPreview(auth.user?.department?.departmentName).catch(() => {})
})
</script>

<style scoped>
.apply-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(280px, 1fr);
  gap: 20px;
  align-items: start;
}

.apply-side {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.flow-steps {
  margin-top: 20px;
}

@media (max-width: 1000px) {
  .apply-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
