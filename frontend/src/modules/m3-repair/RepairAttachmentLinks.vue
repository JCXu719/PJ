<template>
  <div v-if="ticket?.attachments?.length" class="attachment-links">
    <el-button v-for="(attachment, index) in ticket.attachments" :key="attachment.id" link type="primary"
      @click="download(attachment)">
      {{ attachment.stage === 'REPORT' ? '报修照片' : '完工凭证' }} {{ index + 1 }}
    </el-button>
  </div>
</template>

<script setup>
import { ElMessage } from 'element-plus'
import { downloadAttachment } from './service'

const props = defineProps({ ticket: Object })

async function download(attachment) {
  try {
    await downloadAttachment(props.ticket.id, attachment)
  } catch (error) {
    ElMessage.error(error.message || '附件下载失败')
  }
}
</script>

<style scoped>
.attachment-links { display: flex; flex-wrap: wrap; margin-top: 12px; }
</style>
