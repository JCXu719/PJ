<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 身份与权限" title="个人信息" />

    <div class="grid-2">
      <SurfaceCard title="账号信息" icon="user">
        <div class="profile-head">
          <div class="avatar">{{ initial }}</div>
          <div>
            <h3>{{ auth.user?.realName }}</h3>
            <p class="text-sm muted">{{ auth.user?.username }} · {{ auth.user?.userNo }}</p>
            <div class="role-tags">
              <span v-for="role in auth.user?.roles || []" :key="role.roleCode" class="role-tag">{{ role.roleName }}</span>
            </div>
          </div>
        </div>

        <dl class="detail-grid mt-20">
          <div><dt>所属院系 / 部门</dt><dd>{{ auth.user?.department?.departmentName || '—' }}</dd></div>
          <div><dt>授权范围</dt><dd>{{ scope }}</dd></div>
          <div><dt>账号创建时间</dt><dd>{{ fmtDateTime(auth.user?.createdAt) }}</dd></div>
          <div><dt>最近更新时间</dt><dd>{{ fmtDateTime(auth.user?.updatedAt) }}</dd></div>
        </dl>
      </SurfaceCard>

      <SurfaceCard title="联系信息与安全" icon="shield">
        <el-form label-position="top">
          <el-form-item label="手机号">
            <el-input v-model="form.phone" maxlength="11" />
          </el-form-item>
          <el-form-item label="邮箱">
            <el-input v-model="form.email" />
          </el-form-item>
          <div class="inline-actions">
            <el-button type="primary" :loading="saving" @click="save">保存修改</el-button>
            <el-button @click="passwordVisible = true">修改密码</el-button>
          </div>
        </el-form>
      </SurfaceCard>
    </div>

    <el-dialog v-model="passwordVisible" title="修改密码" width="420px">
      <el-form ref="passwordRef" :model="passwordForm" :rules="passwordRules" label-position="top">
        <el-form-item label="当前密码" prop="oldPassword">
          <el-input v-model="passwordForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="passwordForm.newPassword" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input v-model="passwordForm.confirmPassword" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="passwordVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitPassword">确认修改</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import { fmtDateTime } from '@/utils/date'
import { getRole } from '@/constants/roles'
import { useAuthStore } from '@/stores/auth'
import { changePassword, updateUser } from '@/api/d-rbac'
import { apiErrorMessage } from '@/utils/apiError'

const auth = useAuthStore()
const saving = ref(false)
const passwordVisible = ref(false)
const passwordRef = ref()

const form = reactive({
  phone: auth.user?.phone || '',
  email: auth.user?.email || '',
})

const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const passwordRules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度必须为 8-64 个字符', trigger: 'blur' },
    { pattern: /^(?=.*[A-Za-z])(?=.*\d).*$/, message: '密码必须同时包含字母和数字', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== passwordForm.newPassword) callback(new Error('两次输入的密码不一致'))
        else callback()
      },
      trigger: 'blur',
    },
  ],
}

const initial = computed(() => auth.user?.realName?.slice(0, 1) || '访')
const scope = computed(() => getRole(auth.roleCode).scope)

async function save() {
  saving.value = true
  try {
    const updated = await updateUser(auth.user.id, {
      realName: auth.user.realName,
      phone: form.phone,
      email: form.email,
      departmentId: auth.user.department?.departmentId ?? null,
    })
    auth.updateUser(updated)
    ElMessage.success('个人信息已更新')
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '保存失败'))
  } finally {
    saving.value = false
  }
}

async function submitPassword() {
  await passwordRef.value?.validate()
  saving.value = true
  try {
    await changePassword(auth.user.id, { oldPassword: passwordForm.oldPassword, newPassword: passwordForm.newPassword })
    passwordVisible.value = false
    Object.assign(passwordForm, { oldPassword: '', newPassword: '', confirmPassword: '' })
    ElMessage.success('密码修改成功')
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '密码修改失败'))
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.profile-head {
  display: flex;
  align-items: center;
  gap: 16px;
}

.avatar {
  display: grid;
  place-items: center;
  width: 58px;
  height: 58px;
  border-radius: 50%;
  font-size: 22px;
  font-weight: 800;
  color: #f4fbf7;
  background: var(--brand);
}

.profile-head h3 {
  font-size: 19px;
}

.role-tags {
  display: flex;
  gap: 6px;
  margin-top: 8px;
  flex-wrap: wrap;
}

.role-tag {
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--brand);
  background: var(--brand-soft);
}

</style>
