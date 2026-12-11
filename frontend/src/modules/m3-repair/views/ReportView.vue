<template>
  <div>
    <PageHeader eyebrow="M3 · 物业报修" title="故障报修" />

    <div class="report-grid">
      <SurfaceCard title="报修信息" icon="wrench">
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
          <div class="form-grid">
            <el-form-item label="所在空间" prop="roomId">
              <el-select v-model="form.roomId" placeholder="选择教室或自习室" filterable style="width: 100%">
                <el-option v-for="room in rooms" :key="room.id" :label="`${room.roomName} · ${room.campus}`" :value="room.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="座位号（如涉及）">
              <el-input v-model="form.seatNo" placeholder="例如 021，可留空" maxlength="6" />
            </el-form-item>
            <el-form-item label="故障类型" prop="faultType">
              <el-select v-model="form.faultType" placeholder="选择故障类型" style="width: 100%">
                <el-option v-for="type in FAULT_TYPES" :key="type" :label="type" :value="type" />
              </el-select>
            </el-form-item>
            <el-form-item label="具体位置" prop="location">
              <el-input v-model="form.location" placeholder="例如：三层东侧靠窗座位区" />
            </el-form-item>
          </div>
          <el-form-item label="故障描述" prop="description">
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="5"
              maxlength="300"
              show-word-limit
              placeholder="请描述故障现象、影响范围和已尝试的处理方式"
            />
          </el-form-item>
          <div class="inline-actions">
            <el-button type="primary" size="large" :loading="submitting" @click="submit">提交报修</el-button>
            <el-button size="large" @click="formRef?.resetFields()">重置</el-button>
          </div>
        </el-form>
      </SurfaceCard>

      <div class="report-side">
        <SurfaceCard title="处理流程" icon="activity">
          <el-steps direction="vertical" :active="0">
            <el-step title="提交报修" />
            <el-step title="运营派单" />
            <el-step title="维修处理" />
            <el-step title="完工验收" />
            <el-step title="服务评价" />
          </el-steps>
        </SurfaceCard>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import { listRooms } from '@/api/d-space'
import { useAuthStore } from '@/stores/auth'
import { createTicket, FAULT_TYPES } from '../service'

const router = useRouter()
const auth = useAuthStore()
const formRef = ref()
const rooms = ref([])
const submitting = ref(false)

const form = reactive({ roomId: null, seatNo: '', faultType: '', location: '', description: '' })

const rules = {
  roomId: [{ required: true, message: '请选择所在空间', trigger: 'change' }],
  faultType: [{ required: true, message: '请选择故障类型', trigger: 'change' }],
  location: [{ required: true, message: '请填写具体位置', trigger: 'blur' }],
  description: [{ required: true, min: 6, message: '请至少用 6 个字描述故障', trigger: 'blur' }],
}

async function loadRooms() {
  try {
    const page = await listRooms({ size: 50 })
    rooms.value = (page.items || []).filter((room) => room.status === 'NORMAL')
  } catch (error) {
    ElMessage.error(error.message || '空间列表加载失败')
  }
}

async function submit() {
  await formRef.value?.validate()
  submitting.value = true
  try {
    const room = rooms.value.find((item) => item.id === form.roomId)
    const ticket = await createTicket({
      ...form,
      roomName: room.roomName,
      reporterId: auth.user.id,
      reporterName: auth.user.realName,
    })
    ElMessage.success(`工单 ${ticket.code} 已提交，等待派单`)
    router.push('/repairs/my')
  } catch (error) {
    ElMessage.error(error.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

onMounted(loadRooms)
</script>

<style scoped>
.report-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(280px, 1fr);
  gap: 20px;
  align-items: start;
}

.report-side {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

@media (max-width: 1000px) {
  .report-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
