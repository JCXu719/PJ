<template>
  <div class="auth-page">
    <section class="auth-brand">
      <div class="brand-heading">
        <div class="brand-mark"><AppIcon name="campus" size="lg" /></div>
        <div>
          <strong>校园资源服务平台</strong>
          <span>Campus Resource Platform</span>
        </div>
      </div>

      <p class="brand-line">自习座位 · 教室审批 · 物业报修</p>

      <div class="demo-block">
        <p class="demo-title">演示账号 · 密码均为 {{ DEMO_PASSWORD }}</p>
        <div class="demo-grid">
          <button v-for="role in ROLE_LIST" :key="role.code" type="button" class="demo-chip" @click="loginAs(role)">
            {{ role.name }} <small>{{ role.username }}</small>
          </button>
        </div>
      </div>
    </section>

    <section class="auth-panel">
      <div class="auth-card">
        <h2>登录平台</h2>

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
          <el-form-item label="用户名" prop="username">
            <el-input v-model="form.username" placeholder="请输入用户名" size="large" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" show-password placeholder="请输入密码" size="large" @keyup.enter="submit" />
          </el-form-item>
          <el-button type="primary" size="large" class="submit-button" :loading="loading" @click="submit">登录</el-button>
        </el-form>

        <div class="auth-footer">
          <span>还没有账号？</span>
          <router-link to="/register">注册</router-link>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { DEMO_PASSWORD, ROLE_LIST } from '@/constants/roles'
import { apiErrorMessage } from '@/utils/apiError'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const formRef = ref()
const loading = ref(false)
const form = reactive({ username: 'student01', password: DEMO_PASSWORD })
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

function redirect() {
  const target = route.query.redirect
  router.push(typeof target === 'string' && target.startsWith('/') ? target : auth.homePath)
}

async function submit() {
  await formRef.value?.validate()
  loading.value = true
  try {
    await auth.login(form.username, form.password)
    ElMessage.success(`欢迎回来，${auth.user.realName}`)
    redirect()
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '登录失败'))
  } finally {
    loading.value = false
  }
}

async function loginAs(role) {
  form.username = role.username
  form.password = DEMO_PASSWORD
  loading.value = true
  try {
    await auth.login(role.username, DEMO_PASSWORD)
    ElMessage.success(`已以${role.name}身份登录`)
    redirect()
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '登录失败'))
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.auth-page {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(420px, 0.95fr);
  min-height: 100vh;
  background: var(--canvas);
}

.auth-brand {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 34px;
  padding: 48px clamp(28px, 5vw, 72px);
  color: #f4fbf7;
  background:
    radial-gradient(circle at 85% 12%, rgba(246, 207, 115, 0.18), transparent 22rem),
    linear-gradient(165deg, #174d3f 0%, #0d3a2e 100%);
}

.brand-heading {
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  border-radius: 12px;
  color: #103b30;
  background: var(--accent);
}

.brand-heading strong {
  display: block;
  font-size: 15px;
}

.brand-heading span {
  display: block;
  margin-top: 2px;
  font-size: 10.5px;
  letter-spacing: 0.16em;
  text-transform: uppercase;
  color: rgba(244, 251, 247, 0.5);
}

.brand-line {
  font-size: 15px;
  letter-spacing: 0.04em;
  color: rgba(244, 251, 247, 0.72);
}

.demo-block {
  margin-top: auto;
  padding: 18px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.06);
}

.demo-title {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: rgba(244, 251, 247, 0.75);
}

.demo-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
  gap: 8px;
  margin-top: 12px;
}

.demo-chip {
  padding: 8px 10px;
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 9px;
  font-size: 12.5px;
  color: #f4fbf7;
  background: rgba(255, 255, 255, 0.04);
  text-align: left;
  cursor: pointer;
}

.demo-chip small {
  display: block;
  margin-top: 2px;
  font-size: 10.5px;
  color: rgba(244, 251, 247, 0.5);
}

.demo-chip:hover {
  border-color: #f6cf73;
  background: rgba(246, 207, 115, 0.12);
}

.auth-panel {
  display: grid;
  place-items: center;
  padding: 40px 24px;
}

.auth-card {
  width: min(420px, 100%);
}

.auth-card h2 {
  margin-top: 6px;
  font-size: 28px;
}

.submit-button {
  width: 100%;
  margin-top: 6px;
}

.auth-footer {
  display: flex;
  gap: 6px;
  margin-top: 18px;
  font-size: 13px;
  color: var(--ink-soft);
}

.auth-footer a {
  font-weight: 600;
}

@media (max-width: 960px) {
  .auth-page {
    grid-template-columns: minmax(0, 1fr);
  }

  .auth-brand {
    padding: 32px 22px;
    gap: 22px;
  }

  .auth-panel {
    padding: 28px 20px 60px;
  }
}
</style>
