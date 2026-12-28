<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { approveClassroomApplication, rejectClassroomApplication } from '@/api/m2-classroom'

const props = defineProps({ detail: { type: Object, required: true }, approval: Boolean })
const emit = defineEmits(['refresh'])
const busy = ref(false)
const opinion = ref('')
const current = computed(() => props.detail.approvalTasks.find(task =>
  task.stepNo === props.detail.currentStepNo && task.status === 'PENDING'))
const review = computed(() => props.approval && props.detail.status === 'PENDING_APPROVAL' && current.value)

async function submit(action) {
  if (busy.value) return
  const reject = action === 'reject'
  if (reject && !opinion.value.trim()) {
    ElMessage.warning('请填写驳回理由')
    return
  }
  busy.value = true
  try {
    const { applicationId, version } = props.detail
    const send = reject ? rejectClassroomApplication : approveClassroomApplication
    await send(applicationId, {
      version, taskId: current.value.taskId, opinion: opinion.value.trim(),
    })
    ElMessage.success(reject ? '申请已驳回' : '本级审批已通过，请查看最新进度')
    emit('refresh')
  } catch (e) {
    ElMessage.error(e.message)
    if (e.response?.status === 409) emit('refresh')
  } finally { busy.value = false }
}
</script>

<template>
  <div v-if="review">
    <el-input v-model="opinion" type="textarea" maxlength="500" show-word-limit
      placeholder="审批意见（驳回时必填）" :disabled="busy" />
    <el-button type="primary" :loading="busy" @click="submit('approve')">通过本级审批</el-button>
    <el-button type="danger" plain :disabled="busy" @click="submit('reject')">驳回申请</el-button>
  </div>
  <p v-else-if="detail.status === 'RESOURCE_CONFIRMING'">已完成审批，正在等待教室占用确认。</p>
</template>

<style scoped>
.el-textarea { margin-bottom: 16px; }
</style>
