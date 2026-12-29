<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { approveClassroomApplication } from '@/api/m2-classroom'

const props = defineProps({ detail: { type: Object, required: true }, approval: Boolean })
const emit = defineEmits(['refresh'])
const busy = ref(false)
const opinion = ref('')
const current = computed(() => props.detail.approvalTasks.find(task =>
  task.stepNo === props.detail.currentStepNo && task.status === 'PENDING'))
const review = computed(() => props.approval && props.detail.status === 'PENDING_APPROVAL' && current.value)

async function submit() {
  if (busy.value) return
  busy.value = true
  try {
    const { applicationId, version } = props.detail
    await approveClassroomApplication(applicationId, {
      version, taskId: current.value.taskId, opinion: opinion.value.trim(),
    })
    ElMessage.success('本级审批已通过，请查看最新进度')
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
      placeholder="审批意见（选填）" :disabled="busy" />
    <el-button type="primary" :loading="busy" @click="submit">通过本级审批</el-button>
  </div>
  <p v-else-if="detail.status === 'RESOURCE_CONFIRMING'">已完成审批，正在等待教室占用确认。</p>
</template>

<style scoped>
.el-textarea { margin-bottom: 16px; }
</style>
