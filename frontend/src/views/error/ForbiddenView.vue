<template>
  <div class="error-page">
    <div class="error-icon"><AppIcon name="shield" size="lg" /></div>
    <p class="error-code">403 · 无权访问</p>
    <h1>当前角色没有访问该页面的权限</h1>
    <p class="error-desc">
      当前身份「{{ auth.roleName }}」无权访问<template v-if="from"> <code>{{ from }}</code></template>。
    </p>
    <div class="error-actions">
      <el-button type="primary" @click="router.push(auth.homePath)">返回工作台</el-button>
      <el-button @click="router.back()">返回上一页</el-button>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const from = computed(() => route.query.from || '')
</script>

<style scoped>
.error-page {
  max-width: 560px;
  margin: 9vh auto 0;
  padding: 40px 32px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-soft);
  text-align: center;
}

.error-icon {
  display: grid;
  place-items: center;
  width: 58px;
  height: 58px;
  margin: 0 auto 18px;
  border-radius: 16px;
  color: var(--brand);
  background: var(--brand-soft);
}

.error-code {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.12em;
  color: var(--ink-faint);
}

.error-page h1 {
  margin-top: 10px;
  font-size: 21px;
  line-height: 1.45;
}

.error-desc {
  margin-top: 12px;
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--ink-soft);
}

.error-desc code {
  color: var(--brand);
}

.error-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
  margin-top: 24px;
  flex-wrap: wrap;
}
</style>
