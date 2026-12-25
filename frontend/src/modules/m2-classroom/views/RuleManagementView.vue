<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import { listDepartments } from '@/api/d-rbac'
import { listRules, saveRule, toggleRule } from '../service.real'

const roles = { DEPARTMENT_APPROVER: '院系审批员', CLASSROOM_ADMIN: '教室管理员' }
const departments = ref([])
const rows = ref([])
const page = ref(1)
const total = ref(0)
const form = ref(null)
const visible = ref(false)
const busy = ref(false)
const loading = ref(false)
const error = ref('')
const names = computed(() => new Map(departments.value.map(d => [String(d.departmentId), d.departmentName])))
const step = () => ({ name: '院系审批', role: 'DEPARTMENT_APPROVER' })
let request = 0

async function refresh(next = page.value) {
  const current = ++request
  loading.value = true
  try {
    const data = await listRules({ page: next, size: 20 })
    if (current !== request) return
    rows.value = data.items
    total.value = data.total
    page.value = next
  } catch (e) {
    if (current !== request) return
    rows.value = []
    total.value = 0
    ElMessage.error(e.message)
  } finally {
    if (current === request) loading.value = false
  }
}

onMounted(async () => {
  refresh()
  try { departments.value = await listDepartments() }
  catch (e) { ElMessage.error(e.message) }
})

function edit(row) {
  error.value = ''
  form.value = row
    ? { ...row, steps: row.steps.map(item => ({ ...item })) }
    : { code: '', name: '', timeoutMinutes: 60, steps: [step()] }
  visible.value = true
}

function move(index, offset) {
  const steps = form.value.steps
  steps.splice(index + offset, 0, steps.splice(index, 1)[0])
}

async function submit() {
  const { id, code, name, roomId, departmentId, timeoutMinutes, steps, version } = form.value
  if (!code || !name || !timeoutMinutes || steps.some(s => !s.name)) {
    error.value = '请填写编码、规则名称、时限和每级节点名称'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await saveRule({ id, code, name, roomId: roomId || null, departmentId: departmentId || null,
      timeoutMinutes, steps, version })
    visible.value = false
    ElMessage.success(id ? '规则已更新' : '规则已创建，启用后生效')
    await refresh(id ? page.value : 1)
  } catch (e) {
    error.value = e.message
    if (e.code === 'M2_RULE_CHANGED') await refresh()
  } finally { busy.value = false }
}

async function toggle(row, value) {
  busy.value = true
  try {
    await toggleRule(row.id, value, row.version)
    ElMessage.success(value ? '规则已启用' : '规则已停用')
  } catch (e) { ElMessage.error(e.message) }
  finally {
    await refresh()
    busy.value = false
  }
}
</script>

<template>
  <PageHeader eyebrow="M2 · 整教室预约与审批" title="审批规则配置">
    <template #actions>
      <el-button type="primary" :disabled="busy" @click="edit()">新增规则</el-button>
    </template>
  </PageHeader>
  <SurfaceCard title="规则列表" icon="sliders">
    <el-table v-loading="loading" :data="rows" empty-text="暂无审批规则">
      <el-table-column label="名称 / 编码" min-width="165">
        <template #default="{ row }"><strong>{{ row.name }}</strong><br />{{ row.code }}</template>
      </el-table-column>
      <el-table-column label="适用范围" min-width="165">
        <template #default="{ row }">
          {{ row.departmentId ? names.get(row.departmentId) || '院系 ' + row.departmentId : '全部院系' }}
          <br />{{ row.roomId ? '教室 ' + row.roomId : '全部教室' }}
        </template>
      </el-table-column>
      <el-table-column label="审批顺序" min-width="210">
        <template #default="{ row }">{{ row.steps.map(s => s.name).join(' → ') }}</template>
      </el-table-column>
      <el-table-column label="总时限" width="120">
        <template #default="{ row }">{{ row.timeoutMinutes }} 分钟</template>
      </el-table-column>
      <el-table-column label="启用" width="80">
        <template #default="{ row }">
          <el-switch :model-value="row.enabled" :disabled="busy" :aria-label="row.name" @change="toggle(row, $event)" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="80">
        <template #default="{ row }"><el-button link type="primary" :disabled="busy" @click="edit(row)">编辑</el-button></template>
      </el-table-column>
    </el-table>
    <el-pagination :total="total" :current-page="page" :page-size="20" layout="total, prev, pager, next" @current-change="refresh" />
  </SurfaceCard>
  <el-dialog v-model="visible" :title="form?.id ? '编辑审批规则' : '新增审批规则'" width="min(94vw, 720px)"
    :show-close="!busy" :close-on-click-modal="false" :close-on-press-escape="!busy">
    <el-form v-if="form" label-position="top" :disabled="busy" @submit.prevent>
      <div class="fields">
        <el-form-item label="规则编码" required><el-input v-model.trim="form.code" maxlength="64" :disabled="!!form.id" /></el-form-item>
        <el-form-item label="规则名称" required><el-input v-model.trim="form.name" maxlength="100" /></el-form-item>
        <el-form-item label="适用院系">
          <el-select v-model="form.departmentId" clearable placeholder="全部院系">
            <el-option v-for="d in departments" :key="d.departmentId" :label="d.departmentName" :value="String(d.departmentId)" />
          </el-select>
        </el-form-item>
        <el-form-item label="教室 ID"><el-input v-model.trim="form.roomId" maxlength="19" placeholder="留空适用全部教室" /></el-form-item>
      </div>
      <el-form-item label="整体审批时限（分钟）" required>
        <el-input-number v-model="form.timeoutMinutes" :min="1" :max="2147483647" :precision="0" />
      </el-form-item>
      <strong>审批顺序</strong>
      <p>修改仅影响新申请。范围留空时，对应节点需有全局授权的审批人。</p>
      <div v-for="(item, index) in form.steps" :key="index" class="step">
        <span>{{ index + 1 }}</span>
        <el-input v-model.trim="item.name" maxlength="64" placeholder="节点名称" />
        <el-select v-model="item.role">
          <el-option v-for="(label, key) in roles" :key="key" :value="key" :label="label" />
        </el-select>
        <div>
          <el-button link :disabled="!index" @click="move(index, -1)">上移</el-button>
          <el-button link :disabled="index === form.steps.length - 1" @click="move(index, 1)">下移</el-button>
          <el-button link type="danger" :disabled="form.steps.length === 1" @click="form.steps.splice(index, 1)">删除</el-button>
        </div>
      </div>
      <el-button plain @click="form.steps.push({ name: '教室审批', role: 'CLASSROOM_ADMIN' })">添加节点</el-button>
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="busy" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.fields, .step { display: grid; gap: 0 16px; grid-template-columns: repeat(2, minmax(0, 1fr)); }
.step { grid-template-columns: auto 1fr 1fr auto; align-items: center; margin-bottom: 12px; }
.el-pagination, .el-alert { margin-top: 16px; }
@media (max-width: 640px) {
  .fields, .step { grid-template-columns: 1fr; gap: 8px; }
}
</style>
