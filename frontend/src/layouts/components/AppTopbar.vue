<template>
  <header class="topbar">
    <div class="topbar-side">
      <button class="icon-button mobile-menu" type="button" title="打开导航" @click="$emit('toggle-menu')">
        <AppIcon name="menu" />
      </button>
      <div class="page-context">
        <p>{{ route.meta.navGroup || '校园资源服务平台' }}</p>
        <h2>{{ route.meta.title || '校园资源服务平台' }}</h2>
      </div>
    </div>

    <div class="topbar-side">
      <span v-if="auth.isMock" class="demo-badge">演示数据</span>

      <el-dropdown v-if="auth.isMock" trigger="click" @command="switchRole">
        <button class="role-button" type="button" title="切换演示身份">
          <AppIcon name="shield" />
          <span>{{ auth.roleName }}</span>
          <AppIcon name="chevron" size="sm" />
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item v-for="role in ROLE_LIST" :key="role.code" :command="role.code" :disabled="role.code === auth.roleCode">
              {{ role.name }} · {{ role.realName }}
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>

      <button class="icon-button has-dot" type="button" title="查看通知" @click="router.push('/notifications')">
        <AppIcon name="bell" />
      </button>

      <el-dropdown trigger="click" @command="onUserCommand">
        <button class="user-button" type="button">
          <span class="user-avatar">{{ initial }}</span>
          <span class="user-meta">
            <strong>{{ auth.user?.realName }}</strong>
            <small>{{ auth.roleName }}</small>
          </span>
          <AppIcon name="chevron" size="sm" />
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="profile">个人信息</el-dropdown-item>
            <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { ROLE_LIST } from '@/constants/roles'

defineEmits(['toggle-menu'])

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const initial = computed(() => auth.user?.realName?.slice(0, 1) || '访')

function switchRole(code) {
  auth.switchRole(code)
  ElMessage.success(`已切换为${auth.roleName}视角`)
  router.push(auth.homePath)
}

async function onUserCommand(command) {
  if (command === 'profile') {
    router.push('/profile')
    return
  }
  if (command === 'logout') {
    await auth.logout()
    router.push('/login')
  }
}
</script>

<style scoped>
.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: var(--topbar-height);
  padding: 0 32px;
  border-bottom: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(10px);
}

.topbar-side {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.page-context p {
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
  text-transform: uppercase;
  color: var(--ink-faint);
}

.page-context h2 {
  margin-top: 2px;
  font-size: 16px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.icon-button {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
  color: var(--ink-soft);
  cursor: pointer;
  position: relative;
}

.icon-button:hover {
  border-color: var(--brand);
  color: var(--brand);
}

.icon-button.has-dot::after {
  content: "";
  position: absolute;
  top: 8px;
  right: 8px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--accent);
  border: 1.5px solid #fff;
}

.mobile-menu {
  display: none;
}

.demo-badge {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  color: #94620b;
  background: var(--accent-soft);
  white-space: nowrap;
}

.role-button {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 12px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface);
  color: var(--ink);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}

.role-button:hover {
  border-color: var(--brand);
  color: var(--brand);
}

.user-button {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 5px 10px 5px 5px;
  border: 1px solid transparent;
  border-radius: 999px;
  background: var(--surface-soft);
  cursor: pointer;
}

.user-button:hover {
  border-color: var(--line-strong);
}

.user-avatar {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  font-size: 12.5px;
  font-weight: 700;
  color: #f4fbf7;
  background: var(--brand);
}

.user-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.2;
}

.user-meta strong {
  font-size: 12.5px;
}

.user-meta small {
  font-size: 10.5px;
  color: var(--ink-faint);
}

@media (max-width: 960px) {
  .topbar {
    padding: 0 16px;
  }

  .mobile-menu {
    display: grid;
  }

  .demo-badge,
  .role-button span,
  .user-meta {
    display: none;
  }

  .role-button {
    padding: 7px 9px;
  }
}
</style>
