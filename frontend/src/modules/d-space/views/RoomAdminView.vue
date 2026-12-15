<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 空间与座位主数据" title="自习室管理">
      <template #actions>
        <el-button v-if="globalAccess" type="primary" :disabled="saving" @click="openCreate">
          <AppIcon name="plus" />&nbsp;登记自习室
        </el-button>
      </template>
    </PageHeader>

    <SurfaceCard title="空间列表" icon="building" flush>
      <div class="filter-bar surface-body">
        <el-input v-model="keyword" maxlength="100" placeholder="空间编号或名称" clearable>
          <template #prefix><AppIcon name="search" size="sm" /></template>
        </el-input>
        <el-select v-model="status" placeholder="全部状态" clearable>
          <el-option label="正常" value="NORMAL" />
          <el-option label="已停用" value="DISABLED" />
          <el-option label="已注销" value="RETIRED" />
        </el-select>
        <div class="filter-bar-spacer" />
        <el-button :loading="loading" @click="load()">刷新</el-button>
      </div>

      <el-alert v-if="error" type="error" :title="'空间列表加载失败：' + error" :closable="false" />
      <el-table v-else v-loading="loading" :data="result?.items || []" style="width: 100%">
        <el-table-column label="空间" min-width="220">
          <template #default="{ row }">
            <strong>{{ row.roomName }}</strong>
            <p class="text-xs faint mt-8">{{ row.roomCode }}</p>
          </template>
        </el-table-column>
        <el-table-column label="位置" min-width="190">
          <template #default="{ row }">{{ [row.campus, row.building, row.floor == null ? '' : row.floor + 'F'].filter(Boolean).join(' · ') }}</template>
        </el-table-column>
        <el-table-column label="类型" width="130">
          <template #default="{ row }">{{ TYPE_LABELS[row.roomType] || row.roomType }}</template>
        </el-table-column>
        <el-table-column prop="capacity" label="容量" width="80" />
        <el-table-column label="归属" width="130">
          <template #default="{ row }">{{ row.departmentName || (row.departmentId ? '院系 ' + row.departmentId : '全校统一开放') }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :status="row.status" />
            <p v-if="row.statusReason" class="text-xs faint mt-8">{{ row.statusReason }}</p>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="285" fixed="right">
          <template #default="{ row }">
            <div v-if="row.status !== 'RETIRED'" class="inline-actions">
              <el-button size="small" :disabled="saving" @click="openEdit(row)">编辑</el-button>
              <el-button size="small" :disabled="saving" @click="openOpening(row)">开放时间</el-button>
              <el-button v-if="row.status === 'NORMAL'" size="small" :disabled="saving" @click="changeStatus(row, 'DISABLED')">停用</el-button>
              <el-button v-else-if="row.status === 'DISABLED'" size="small" :disabled="saving" @click="changeStatus(row, 'NORMAL')">恢复</el-button>
              <el-button v-if="globalAccess" size="small" :disabled="saving" type="danger" plain @click="changeStatus(row, 'RETIRED')">注销</el-button>
            </div>
            <span v-else class="faint">已注销</span>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="result" class="surface-body" layout="total, prev, pager, next"
        :current-page="page" :page-size="size" :total="result.total" @current-change="load" />
    </SurfaceCard>

    <el-dialog v-model="formVisible" :before-close="closeDialog" destroy-on-close :title="editing ? '编辑自习室' : '登记自习室'" width="620px">
      <el-alert v-if="departmentError" :title="'院系加载失败：' + departmentError" type="error" :closable="false" />
      <el-form ref="formRef" :disabled="saving" :model="form" :rules="formRules" label-position="top">
        <div class="form-grid">
          <el-form-item label="空间编号" prop="roomCode">
            <el-input v-model="form.roomCode" :disabled="!globalAccess" maxlength="32" placeholder="如 HD-J1-A101" />
          </el-form-item>
          <el-form-item label="空间名称" prop="roomName">
            <el-input v-model="form.roomName" maxlength="100" placeholder="如 第一教学楼 A101" />
          </el-form-item>
          <el-form-item label="校区" prop="campus">
            <el-input v-model="form.campus" :disabled="!globalAccess" maxlength="50" placeholder="如 邯郸校区" />
          </el-form-item>
          <el-form-item label="楼宇" prop="building">
            <el-input v-model="form.building" :disabled="!globalAccess" maxlength="50" placeholder="如 第一教学楼" />
          </el-form-item>
          <el-form-item label="楼层" prop="floor">
            <el-input-number v-model="form.floor" :disabled="!globalAccess" :min="-10" :max="200" step-strictly style="width: 100%" />
          </el-form-item>
          <el-form-item label="空间类型" prop="roomType">
            <el-select v-model="form.roomType" :disabled="!globalAccess" style="width: 100%">
              <el-option label="普通教室" value="CLASSROOM" />
              <el-option label="图书馆自习室" value="LIBRARY_STUDY" />
              <el-option label="其他自习空间" value="OTHER_STUDY" />
            </el-select>
          </el-form-item>
          <el-form-item label="容量（人）" prop="capacity">
            <el-input-number v-model="form.capacity" :disabled="!globalAccess" :min="1" :max="2147483647" step-strictly style="width: 100%" />
          </el-form-item>
          <el-form-item label="所属院系（留空为全校开放）">
            <el-select v-model="form.departmentId" :disabled="!globalAccess" placeholder="全校统一开放" clearable style="width: 100%">
              <el-option v-for="dept in departments" :key="dept.departmentId" :label="dept.departmentName" :value="dept.departmentId" />
            </el-select>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="saving" @click="formVisible = false">取消</el-button>
          <el-button type="primary" :disabled="!!departmentError || departmentLoading" :loading="saving" @click="saveRoom">保存</el-button>
        </div>
      </template>
    </el-dialog>

    <el-drawer v-model="openingVisible" :title="`开放时间 · ${openingRoom?.roomName || ''}`"
      size="min(660px, 100%)" :before-close="closeDialog" @close="opening.reset">
      <div v-loading="openingLoading" class="opening-editor">
        <el-alert v-if="openingError" type="error" :title="'读取失败，无法替换配置：' + openingError" :closable="false" />
        <template v-if="openingSlots">
          <el-table :data="openingSlots" size="small" empty-text="整周暂无开放时段">
            <el-table-column label="星期" width="64">
              <template #default="{ row }">{{ WEEKDAYS[row.weekday - 1] }}</template>
            </el-table-column>
            <el-table-column label="开始时间" min-width="132">
              <template #default="{ row }">
                <el-time-picker v-model="row.openTime" value-format="HH:mm:ss" format="HH:mm:ss"
                  :disabled="saving" :clearable="false" style="width: 100%" />
              </template>
            </el-table-column>
            <el-table-column label="结束时间" min-width="132">
              <template #default="{ row }">
                <el-time-picker v-model="row.closeTime" value-format="HH:mm:ss" format="HH:mm:ss"
                  :disabled="saving" :clearable="false" style="width: 100%" />
              </template>
            </el-table-column>
            <el-table-column label="启用" width="62">
              <template #default="{ row }"><el-switch v-model="row.isEnabled" :disabled="saving" /></template>
            </el-table-column>
            <el-table-column width="64">
              <template #default="{ $index }">
                <el-button link type="danger" :disabled="saving" @click="openingSlots.splice($index, 1)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="add-slot">
            <el-select v-model="weekday" size="small" style="width: 96px" :disabled="saving">
              <el-option v-for="(day, index) in WEEKDAYS" :key="day" :label="day" :value="index + 1" />
            </el-select>
            <el-button size="small" :disabled="saving" @click="addSlot">添加时段</el-button>
            <span class="text-xs faint">保存将替换整周配置，共 {{ openingSlots.length }} 条</span>
          </div>
        </template>
        <div class="drawer-footer">
          <el-button :disabled="saving" @click="openingVisible = false">关闭</el-button>
          <el-button type="primary" :loading="saving" :disabled="!openingSlots || openingLoading" @click="saveOpening">
            保存开放时间
          </el-button>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { createRoom, listOpeningTimes, listRooms, replaceOpeningTimes, updateRoom, updateRoomStatus } from '@/api/d-space'
import { listDepartments } from '@/api/d-rbac'
import { hasGlobalAccess, roomPayload, slotError, slotPayload } from '../model'
import { confirmStatus, useQuery, useSave } from '../admin'

const auth = useAuthStore()
const globalAccess = computed(() => hasGlobalAccess(auth.user?.roles))
const WEEKDAYS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const TYPE_LABELS = { CLASSROOM: '普通教室', LIBRARY_STUDY: '图书馆自习室', OTHER_STUDY: '其他自习空间' }
const { saving, save } = useSave()
const { data: result, loading, error, run } = useQuery()
const keyword = ref('')
const status = ref('')
const page = ref(1)
const size = 20

function load(next = page.value) {
  page.value = next
  return run(() => listRooms({
    viewMode: 'ADMIN', page: next, size, keyword: keyword.value || undefined, status: status.value || undefined,
  }))
}

watch([keyword, status], () => load(1))
onMounted(() => load())

function closeDialog(done) {
  if (!saving.value) done()
}

const { data: departments, error: departmentError, loading: departmentLoading, run: fetchDepartments } = useQuery()
const formVisible = ref(false)
const editing = ref(null)
const formRef = ref()
const form = reactive({})
const formRules = {
  roomCode: [{ required: true, whitespace: true, message: '请输入空间编号', trigger: 'blur' }],
  roomName: [{ required: true, whitespace: true, message: '请输入空间名称', trigger: 'blur' }],
  campus: [{ required: true, whitespace: true, message: '请输入校区', trigger: 'blur' }],
  roomType: [{ required: true, message: '请选择空间类型', trigger: 'change' }],
  capacity: [{ required: true, type: 'integer', min: 1, message: '请输入正整数容量', trigger: 'change' }],
}

function openCreate() {
  openEdit(null)
}

function openEdit(row) {
  editing.value = row
  Object.assign(form, row ? roomPayload(row) : {
    roomCode: '', roomName: '', campus: '', building: null, floor: 1, roomType: 'CLASSROOM', capacity: 40, departmentId: null,
  })
  formVisible.value = true
  fetchDepartments(async () => {
    const data = await listDepartments()
    const items = Array.isArray(data) ? data : data.items
    if (!Array.isArray(items)) throw new Error('院系列表格式错误')
    return items
  })
}

async function saveRoom() {
  if (!departments.value || !(await formRef.value?.validate().catch(() => false))) return
  const id = editing.value?.id
  const body = roomPayload(form)
  return save(() => id ? updateRoom(id, body) : createRoom(body), id ? '空间信息已更新' : '空间登记成功', () => {
    formVisible.value = false
    return load()
  })
}

function changeStatus(row, target) {
  return save(async () => {
    const body = await confirmStatus(row.roomName, target)
    await updateRoomStatus(row.id, body)
  }, '空间状态已更新', () => load(status.value ? 1 : page.value))
}

const openingVisible = ref(false)
const openingRoom = ref(null)
const weekday = ref(1)
const opening = useQuery()
const { data: openingSlots, loading: openingLoading, error: openingError } = opening

function openOpening(row) {
  openingRoom.value = row
  weekday.value = 1
  openingVisible.value = true
  return opening.run(async () => {
    const data = await listOpeningTimes(row.id, { viewMode: 'ADMIN' })
    if (!Array.isArray(data.items) || data.items.some(slot => slot.roomId !== row.id || typeof slot.isEnabled !== 'boolean')) {
      throw new Error('开放时间响应不完整')
    }
    return data.items.map(slotPayload)
  })
}

function addSlot() {
  openingSlots.value.push({ weekday: weekday.value, openTime: '08:00:00', closeTime: '22:00:00', isEnabled: true })
}

function saveOpening() {
  if (!openingSlots.value || openingLoading.value || !openingVisible.value) return
  const slots = openingSlots.value.map(slotPayload)
  const problem = slotError(slots)
  if (problem) return ElMessage.warning(problem.message)
  const room = openingRoom.value
  return save(async () => {
    if (!slots.some(slot => slot.isEnabled)) {
      const action = slots.length ? '禁用整周所有时段' : '清空整周配置'
      await ElMessageBox.confirm(`确认对「${room.roomName}」${action}？保存后将没有开放时段。`, action, { type: 'warning' })
    }
    await replaceOpeningTimes(room.id, slots)
  }, '开放时间已保存', () => {
    openingVisible.value = false
    return load()
  })
}
</script>

<style scoped>
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.opening-editor {
  display: flex;
  flex-direction: column;
  min-height: 100%;
}

.add-slot {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 16px;
  padding: 12px;
  border: 1px dashed var(--line-strong);
  border-radius: 10px;
  flex-wrap: wrap;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: auto;
  padding-top: 20px;
}

@media (max-width: 640px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
