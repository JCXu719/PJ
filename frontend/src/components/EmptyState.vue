<template>
  <div class="empty-state">
    <AppIcon :name="icon" />
    <div>{{ title || text || '暂无数据' }}</div>
    <p v-if="description" class="empty-desc">{{ description }}</p>
    <slot />
  </div>
</template>

<script setup>
import AppIcon from './AppIcon.vue'

defineProps({
  icon: { type: String, default: 'search' },
  text: { type: String, default: '' },
  title: { type: String, default: '' },
  description: { type: String, default: '' },
})
</script>

<style scoped>
.empty-desc {
  margin-top: 6px;
  font-size: 12px;
  color: var(--ink-faint);
}
</style>
