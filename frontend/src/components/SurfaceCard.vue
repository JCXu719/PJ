<template>
  <section class="surface">
    <header v-if="title" class="surface-header">
      <h2 class="surface-title">
        <AppIcon v-if="icon" :name="icon" />
        {{ title }}
      </h2>
      <div v-if="$slots.extra" class="surface-extra">
        <slot name="extra" />
      </div>
    </header>
    <div class="surface-body" :class="{ 'surface-body--flush': flush }">
      <slot />
    </div>
  </section>
</template>

<script setup>
import AppIcon from './AppIcon.vue'

defineProps({
  title: { type: String, default: '' },
  icon: { type: String, default: '' },
  flush: { type: Boolean, default: false },
})
</script>
