<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 身份与权限" title="用户与角色管理">
      <template #actions>
        <el-button :loading="loading" @click="load">
          <AppIcon name="refresh" />&nbsp;刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="role-cards">
      <article v-for="role in roles" :key="role.roleCode" class="role-card">
        <span>{{ role.roleName }}</span>
        <strong>{{ countOf(role.roleCode) }}</strong>
        <small>{{ role.roleCode }}</small>
      </article>
    </div>

    <SurfaceCard title="用户列表" icon="users" flush>
      <div class="filter-bar surface-body">
        <el-input v-model="keyword" placeholder="搜索用户名 / 姓名 / 学工号" clearable>
          <template #prefix><AppIcon name="search" size="sm" /></template>
        </el-input>
        <el-select v-model="roleFilter" placeholder="全部角色" clearable>
          <el-option v-for="role in roles" :key="role.roleCode" :label="role.roleName" :value="role.roleCode" />
        </el-select>
        <div class="filter-bar-spacer" />
        <span class="text-xs faint">共 {{ filteredUsers.length }} 个用户</span>
      </div>

      <el-table v-loading="loading" :data="filteredUsers" style="width: 100%">
        <el-table-column label="用户" min-width="180">
          <template #default="{ row }">
            <strong>{{ row.realName }}</strong>
            <p class="text-xs faint mt-8">{{ row.username }} · {{ row.userNo }}</p>
          </template>
        </el-table-column>
        <el-table-column label="院系 / 部门" min-width="140">
          <template #default="{ row }">{{ row.departmentName || row.department?.departmentName || '—' }}</template>
        </el-table-column>
        <el-table-column label="角色" min-width="190">
          <template #default="{ row }">
            <div class="role-mini">
              <span v-for="role in row.roles" :key="role.roleCode">{{ role.roleName || ROLE_NAME[role.roleCode] || role.roleCode }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="phone" label="手机号" width="130" />
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="250" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <el-button size="small" @click="openEdit(row)">编辑</el-button>
              <el-button size="small" @click="openReset(row)">重置密码</el-button>
              <el-button size="small" type="danger" plain :disabled="row.id === auth.user?.id" @click="remove(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>

    <el-dialog v-model="editVisible" :title="`编辑用户 · ${editing?.realName || ''}`" width="600px">
      <el-form label-position="top">
        <div class="form-grid">
          <el-form-item label="姓名">
            <el-input v-model="editForm.realName" />
          </el-form-item>
          <el-form-item label="所属院系 / 部门">
            <el-select v-model="editForm.departmentId" style="width: 100%">
              <el-option v-for="dept in departments" :key="dept.departmentId" :label="dept.departmentName" :value="dept.departmentId" />
            </el-select>
          </el-form-item>
          <el-form-item label="手机号">
            <el-input v-model="editForm.phone" maxlength="11" />
          </el-form-item>
          <el-form-item label="邮箱">
            <el-input v-model="editForm.email" />
          </el-form-item>
        </div>
        <el-form-item label="角色分配">
          <el-checkbox-group v-model="editForm.roleCodes">
            <el-checkbox v-for="role in roles" :key="role.roleCode" :value="role.roleCode" :label="role.roleCode">
              {{ role.roleName }}
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="editVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="saveEdit">保存</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="resetVisible" :title="`重置密码 · ${editing?.realName || ''}`" width="420px">
      <el-form label-position="top">
        <el-form-item label="新密码">
          <el-input v-model="newPassword" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="resetVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitReset">确认重置</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import AppIcon from '@/components/AppIcon.vue'
import { fmtDateTime } from '@/utils/date'
import { useAuthStore } from '@/stores/auth'
import { ROLE_LIST, ROLE_NAME } from '@/constants/roles'
import { apiErrorMessage } from '@/utils/apiError'
import {
  assignRoles,
  changePassword,
  deleteUser,
  getUserRoles,
  listDepartments,
  listUsers,
  updateUser,
} from '@/api/d-rbac'

const auth = useAuthStore()
const users = ref([])
const roles = ROLE_LIST.map((role) => ({ roleCode: role.code, roleName: role.name }))
const departments = ref([])
const keyword = ref('')
const roleFilter = ref('')
const loading = ref(false)
const saving = ref(false)

const editVisible = ref(false)
const resetVisible = ref(false)
const editing = ref(null)
const newPassword = ref('')
const editForm = reactive({ realName: '', phone: '', email: '', departmentId: null, roleCodes: [] })

const filteredUsers = computed(() => users.value.filter((user) => {
  if (roleFilter.value && !user.roles.some((role) => role.roleCode === roleFilter.value)) return false
  if (!keyword.value) return true
  return `${user.username} ${user.realName} ${user.userNo}`.toLowerCase().includes(keyword.value.toLowerCase())
}))

function countOf(roleCode) {
  return users.value.filter((user) => user.roles.some((role) => role.roleCode === roleCode)).length
}

async function load() {
  loading.value = true
  try {
    const [userPage, deptData] = await Promise.all([
      listUsers({ size: 100 }),
      listDepartments(),
    ])
    users.value = userPage.items || []
    departments.value = Array.isArray(deptData) ? deptData : deptData.items || []
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '用户数据加载失败'))
  } finally {
    loading.value = false
  }
}

function openEdit(user) {
  editing.value = user
  Object.assign(editForm, {
    realName: user.realName,
    phone: user.phone,
    email: user.email,
    departmentId: user.departmentId ?? user.department?.departmentId ?? null,
    roleCodes: user.roles.map((role) => role.roleCode),
  })
  editVisible.value = true
}

async function saveEdit() {
  if (!editForm.roleCodes.length) {
    ElMessage.warning('至少为用户保留一个角色')
    return
  }
  saving.value = true
  try {
    await updateUser(editing.value.id, {
      realName: editForm.realName,
      phone: editForm.phone,
      email: editForm.email,
      departmentId: editForm.departmentId,
    })
    const currentRoles = (await getUserRoles(editing.value.id)).roles || []
    const scopes = new Map(currentRoles.map((role) => [role.roleCode, role]))
    await assignRoles(editing.value.id, editForm.roleCodes.map((code) => {
      const existing = scopes.get(code)
      const scopeType = existing?.scopeType || 'GLOBAL'
      return { roleCode: code, scopeType, scopeRefId: scopeType === 'GLOBAL' ? null : existing?.scopeRefId ?? null }
    }))
    ElMessage.success('用户信息与角色已更新')
    editVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '保存失败'))
  } finally {
    saving.value = false
  }
}

function openReset(user) {
  editing.value = user
  newPassword.value = ''
  resetVisible.value = true
}

async function submitReset() {
  if (!/^(?=.*[A-Za-z])(?=.*\d).{8,64}$/.test(newPassword.value)) {
    ElMessage.warning('密码需为 8-64 位且同时包含字母和数字')
    return
  }
  saving.value = true
  try {
    await changePassword(editing.value.id, { newPassword: newPassword.value })
    ElMessage.success('密码已重置')
    resetVisible.value = false
  } catch (error) {
    ElMessage.error(apiErrorMessage(error, '重置失败'))
  } finally {
    saving.value = false
  }
}

async function remove(user) {
  try {
    await ElMessageBox.confirm(`确认删除用户「${user.realName}」？删除后该账号无法继续登录。`, '删除用户', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
    })
    await deleteUser(user.id)
    ElMessage.success('用户已删除')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(apiErrorMessage(error, '删除失败'))
  }
}

onMounted(load)
</script>

<style scoped>
.role-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
  gap: 12px;
  margin-bottom: 20px;
}

.role-card {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 14px 16px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
}

.role-card span {
  font-size: 12px;
  font-weight: 600;
  color: var(--ink-soft);
}

.role-card strong {
  font-size: 22px;
  font-variant-numeric: tabular-nums;
}

.role-card small {
  font-size: 10px;
  letter-spacing: 0.06em;
  color: var(--ink-faint);
}

.role-mini {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}

.role-mini span {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  background: var(--brand-soft);
  color: var(--brand);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

@media (max-width: 640px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
