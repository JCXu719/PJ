<template>
  <div>
    <PageHeader eyebrow="M2 · 整教室预约与审批" title="审批规则配置">
      <template #actions>
        <el-button type="primary" @click="openCreate">
          <AppIcon name="plus" />&nbsp;新增规则
        </el-button>
      </template>
    </PageHeader>

    <SurfaceCard title="规则列表" icon="sliders" flush>
      <el-table v-loading="loading" :data="rules" style="width: 100%">
        <el-table-column label="规则名称 / 院系" min-width="210">
          <template #default="{ row }">
            <strong>{{ row.name }}</strong>
            <p class="text-xs faint mt-8">{{ row.departmentName }}</p>
          </template>
        </el-table-column>
        <el-table-column prop="scope" label="适用范围" min-width="170" />
        <el-table-column label="审批链" min-width="220">
          <template #default="{ row }">
            <div class="chain">
              <template v-for="(code, index) in row.approverRoleCodes" :key="code">
                <span>{{ roleName(code) }}</span>
                <span v-if="index < row.approverRoleCodes.length - 1" class="arrow">→</span>
              </template>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="审批时限" width="110">
          <template #default="{ row }">{{ row.deadlineHours }} 小时</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-switch :model-value="row.enabled" @change="(value) => toggle(row, value)" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="openEdit(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑审批规则' : '新增审批规则'" width="560px">
      <el-form label-position="top">
        <el-form-item label="规则名称">
          <el-input v-model="form.name" placeholder="例如：计算机学院教室预约审批" />
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="适用院系">
            <el-select v-model="form.departmentName" filterable allow-create style="width: 100%">
              <el-option label="全校" value="全校" />
              <el-option v-for="dept in departmentOptions" :key="dept" :label="dept" :value="dept" />
            </el-select>
          </el-form-item>
          <el-form-item label="审批时限（小时）">
            <el-input-number v-model="form.deadlineHours" :min="1" :max="168" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="适用范围说明">
          <el-input v-model="form.scope" placeholder="例如：计算机学院所属教室" />
        </el-form-item>
        <el-form-item label="审批链（按顺序）">
          <el-checkbox-group v-model="form.approverRoleCodes">
            <el-checkbox value="DEPARTMENT_APPROVER">院系审批员</el-checkbox>
            <el-checkbox value="CLASSROOM_ADMIN">教室管理员</el-checkbox>
            <el-checkbox value="OPERATION_ADMIN">运营管理员</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import AppIcon from '@/components/AppIcon.vue'
import { listDepartments } from '@/api/d-rbac'
import { listRules, saveRule, toggleRule } from '../service.mock'

const rules = ref([])
const departments = ref([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const editingId = ref(null)

const form = reactive({ name: '', departmentName: '全校', scope: '', approverRoleCodes: [], deadlineHours: 24, enabled: true })

const departmentOptions = computed(() => departments.value.map((dept) => dept.departmentName))

function roleName(code) {
  return ({ DEPARTMENT_APPROVER: '院系审批员', CLASSROOM_ADMIN: '教室管理员', OPERATION_ADMIN: '运营管理员' })[code] || code
}

async function load() {
  loading.value = true
  try {
    rules.value = await listRules()
  } finally {
    loading.value = false
  }
}

async function loadDepartments() {
  try {
    const page = await listDepartments()
    departments.value = page.items || []
  } catch {
    departments.value = []
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, { name: '', departmentName: '全校', scope: '', approverRoleCodes: ['DEPARTMENT_APPROVER', 'CLASSROOM_ADMIN'], deadlineHours: 24, enabled: true })
  dialogVisible.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    departmentName: row.departmentName,
    scope: row.scope,
    approverRoleCodes: [...row.approverRoleCodes],
    deadlineHours: row.deadlineHours,
    enabled: row.enabled,
  })
  dialogVisible.value = true
}

async function save() {
  if (!form.name.trim() || !form.approverRoleCodes.length) {
    ElMessage.warning('请填写规则名称并至少选择一个审批角色')
    return
  }
  saving.value = true
  try {
    rules.value = await saveRule({ ...form, id: editingId.value })
    ElMessage.success('规则已保存')
    dialogVisible.value = false
  } catch (error) {
    ElMessage.error(error.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function toggle(row, value) {
  rules.value = await toggleRule(row.id, value)
  ElMessage.success(value ? '规则已启用' : '规则已停用')
}

onMounted(() => {
  load()
  loadDepartments()
})
</script>

<style scoped>
.chain {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 12.5px;
}

.chain span:not(.arrow) {
  padding: 2px 9px;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand);
  font-weight: 600;
}

.chain .arrow {
  color: var(--ink-faint);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}
</style>
