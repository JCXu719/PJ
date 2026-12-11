<template>
  <div class="sidebar-wrap">
    <aside class="sidebar" :class="{ 'is-open': open }" aria-label="主导航">
      <div class="brand">
        <div class="brand-mark"><AppIcon name="campus" size="lg" /></div>
        <div class="brand-copy">
          <strong>校园资源服务平台</strong>
          <span>Campus Resource</span>
        </div>
      </div>

      <div class="identity-card">
        <div class="identity-top">
          <div class="avatar">{{ initial }}</div>
          <div>
            <strong>{{ auth.user?.realName }}</strong>
            <p>{{ auth.roleName }} · {{ auth.user?.department?.departmentName || '全校' }}</p>
          </div>
        </div>
        <div class="identity-scope">
          <AppIcon name="shield" size="sm" />
          <span>{{ scope }}</span>
        </div>
      </div>

      <nav class="sidebar-nav">
        <template v-for="group in groups" :key="group.name">
          <div class="nav-label">{{ group.name }}</div>
          <button
            v-for="item in group.items"
            :key="item.path"
            type="button"
            class="nav-item"
            :class="{ active: route.path === item.path }"
            @click="navigate(item.path)"
          >
            <AppIcon :name="item.icon" />
            <span>{{ item.label }}</span>
          </button>
        </template>
      </nav>
    </aside>
    <div v-if="open" class="sidebar-overlay" @click="$emit('close')" />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { getRole } from '@/constants/roles'

defineProps({
  open: { type: Boolean, default: false },
})

const emit = defineEmits(['close'])
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const initial = computed(() => auth.user?.realName?.slice(0, 1) || '访')
const scope = computed(() => getRole(auth.roleCode).scope)

const groups = computed(() => {
  const bucket = new Map()
  for (const record of router.getRoutes()) {
    const meta = record.meta || {}
    if (!meta.navGroup || !meta.navLabel) continue
    if (!auth.canAccess(meta.roles)) continue
    const group = bucket.get(meta.navGroup) || { name: meta.navGroup, order: meta.groupOrder ?? 99, items: [] }
    if (!group.items.some((item) => item.path === record.path)) {
      group.items.push({ path: record.path, label: meta.navLabel, icon: meta.icon || 'grid', order: meta.navOrder ?? 99 })
    }
    bucket.set(meta.navGroup, group)
  }
  return [...bucket.values()]
    .sort((a, b) => a.order - b.order)
    .map((group) => ({ ...group, items: group.items.sort((a, b) => a.order - b.order) }))
})

function navigate(path) {
  emit('close')
  if (route.path !== path) router.push(path)
}
</script>

<style scoped>
.sidebar-wrap {
  min-width: 0;
}

.sidebar {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  flex-direction: column;
  height: 100vh;
  padding: 22px 14px 16px;
  color: #f4fbf7;
  background:
    linear-gradient(165deg, rgba(255, 255, 255, 0.08), transparent 36%),
    linear-gradient(180deg, #174d3f 0%, #103b30 100%);
}

.brand {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 4px 8px 18px;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border-radius: 11px;
  color: #103b30;
  background: var(--accent);
}

.brand-copy strong {
  display: block;
  font-size: 14.5px;
  letter-spacing: 0.01em;
}

.brand-copy span {
  display: block;
  margin-top: 2px;
  font-size: 10.5px;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: rgba(244, 251, 247, 0.55);
}

.identity-card {
  margin: 0 4px 18px;
  padding: 14px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.07);
}

.identity-top {
  display: flex;
  align-items: center;
  gap: 10px;
}

.avatar {
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  font-size: 14px;
  font-weight: 700;
  color: #103b30;
  background: #f6cf73;
}

.identity-top strong {
  display: block;
  font-size: 13.5px;
}

.identity-top p {
  margin-top: 2px;
  font-size: 11.5px;
  color: rgba(244, 251, 247, 0.65);
}

.identity-scope {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed rgba(255, 255, 255, 0.16);
  font-size: 11px;
  color: rgba(244, 251, 247, 0.7);
}

.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  padding: 0 4px;
}

.nav-label {
  padding: 14px 10px 6px;
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
  color: rgba(244, 251, 247, 0.42);
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  margin-bottom: 2px;
  padding: 10px 12px;
  border: 0;
  border-radius: 9px;
  font-size: 13px;
  color: rgba(244, 251, 247, 0.76);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}

.nav-item:hover {
  color: #ffffff;
  background: rgba(255, 255, 255, 0.08);
}

.nav-item.active {
  color: #103b30;
  background: #f6cf73;
  font-weight: 700;
}

.sidebar-overlay {
  display: none;
}

@media (max-width: 960px) {
  .sidebar {
    position: fixed;
    left: 0;
    top: 0;
    width: var(--sidebar-width);
    transform: translateX(-104%);
    transition: transform 0.22s ease;
  }

  .sidebar.is-open {
    transform: translateX(0);
    box-shadow: 0 24px 60px rgba(9, 30, 23, 0.35);
  }

  .sidebar-overlay {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 25;
    background: rgba(9, 30, 23, 0.42);
  }
}
</style>
