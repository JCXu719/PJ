<template>
  <div class="register-page">
    <div class="register-card">
      <router-link to="/login" class="back-link">← 返回登录</router-link>
      <p class="eyebrow">账号注册</p>
      <h1>注册账号</h1>

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid">
          <el-form-item label="用户名" prop="username">
            <el-input v-model="form.username" placeholder="登录账号" />
            <p class="field-hint text-xs faint">4-50 个字符，登录时使用</p>
          </el-form-item>
          <el-form-item label="学号 / 工号" prop="userNo">
            <el-input v-model="form.userNo" placeholder="唯一编号" />
            <p class="field-hint text-xs faint">最多 30 个字符，系统内不可重复</p>
          </el-form-item>
          <el-form-item label="姓名" prop="realName">
            <el-input v-model="form.realName" placeholder="真实姓名" />
          </el-form-item>
          <el-form-item label="注册身份" prop="userType">
            <el-select v-model="form.userType" placeholder="选择身份">
              <el-option label="学生" value="STUDENT" />
              <el-option label="教师" value="TEACHER" />
              <el-option label="维修人员" value="MAINTENANCE_WORKER" />
            </el-select>
            <p class="field-hint text-xs faint">其他角色由管理员后续分配</p>
          </el-form-item>
          <el-form-item label="所属院系" prop="departmentId">
            <el-select v-model="form.departmentId" placeholder="选择院系" :disabled="form.userType === 'MAINTENANCE_WORKER'">
              <el-option v-for="dept in departments" :key="dept.departmentId" :label="dept.departmentName" :value="dept.departmentId" />
            </el-select>
            <p class="field-hint text-xs faint">{{ form.userType === 'MAINTENANCE_WORKER' ? '维修人员无需选择' : '学生和教师必填' }}</p>
          </el-form-item>
          <el-form-item label="手机号" prop="phone">
            <el-input v-model="form.phone" placeholder="11 位手机号" />
            <p class="field-hint text-xs faint">11 位数字，以 1 开头，用于通知</p>
          </el-form-item>
          <el-form-item label="邮箱" prop="email">
            <el-input v-model="form.email" placeholder="name@campus.edu.cn" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" show-password placeholder="8-64 位" />
            <p class="field-hint text-xs faint">8-64 位，必须同时包含字母和数字</p>
          </el-form-item>
        </div>

        <el-button type="primary" size="large" class="submit-button" :loading="loading" @click="submit">注册并登录</el-button>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listDepartments, register } from '@/api/d-rbac'
import { useAuthStore } from '@/stores/auth'
import { apiErrorMessage } from '@/utils/apiError'

const router = useRouter()
const auth = useAuthStore()
const formRef = ref()
const loading = ref(false)
const departments = ref([])

const form = reactive({
  username: '',
  userNo: '',
  realName: '',
  userType: 'STUDENT',
  departmentId: null,
  phone: '',
  email: '',
  password: '',
})

const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 4, max: 50, message: '用户名长度必须为 4-50 个字符', trigger: 'blur' },
  ],
  userNo: [
    { required: true, message: '请输入学号或工号', trigger: 'blur' },
    { max: 30, message: '学号/工号长度不能超过 30 个字符', trigger: 'blur' },
  ],
  realName: [
    { required: true, message: '请输入姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过 50 个字符', trigger: 'blur' },
  ],
  userType: [{ required: true, message: '请选择身份', trigger: 'change' }],
  departmentId: [
    {
      validator: (rule, value, callback) => {
        if (form.userType === 'MAINTENANCE_WORKER') callback()
        else if (!value) callback(new Error('学生和教师必须选择所属院系'))
        else callback()
      },
      trigger: 'change',
    },
  ],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' },
  ],
  email: [{ required: true, message: '请输入邮箱', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度必须为 8-64 个字符', trigger: 'blur' },
    { pattern: /^(?=.*[A-Za-z])(?=.*\d).*$/, message: '密码必须同时包含字母和数字', trigger: 'blur' },
  ],
}

onMounted(async () => {
  try {
    const data = await listDepartments()
    departments.value = Array.isArray(data) ? data : data.items || []
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '院系列表加载失败'))
  }
})

async function submit() {
  await formRef.value?.validate()
  loading.value = true
  try {
    const data = await register({ ...form })
    localStorage.setItem('cr_access_token', data.accessToken)
    localStorage.setItem('cr_user', JSON.stringify(data.user))
    await auth.refreshProfile()
    ElMessage.success('注册成功，已自动登录')
    router.push(auth.homePath)
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '注册失败'))
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.register-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 40px 20px;
  background:
    radial-gradient(circle at 12% 8%, rgba(21, 95, 75, 0.1), transparent 24rem),
    var(--canvas);
}

.register-card {
  width: min(760px, 100%);
  padding: clamp(26px, 4vw, 42px);
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow);
}

.back-link {
  display: inline-block;
  margin-bottom: 20px;
  font-size: 13px;
  color: var(--ink-soft);
}

.register-card h1 {
  margin-top: 4px;
  font-size: 26px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.field-hint {
  margin: 4px 0 0;
  line-height: 1.4;
}

.submit-button {
  width: 100%;
  margin-top: 8px;
}

@media (max-width: 720px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
