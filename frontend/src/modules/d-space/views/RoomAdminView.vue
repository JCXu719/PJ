<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 空间与座位主数据" title="自习室管理">
      <template #actions>
        <el-button type="primary" @click="openCreate">
          <AppIcon name="plus" />&nbsp;登记自习室
        </el-button>
      </template>
    </PageHeader>

    <SurfaceCard title="空间列表" icon="building" flush>
      <div class="filter-bar surface-body">
        <el-input v-model="keyword" placeholder="空间编号或名称" clearable>
          <template #prefix><AppIcon name="search" size="sm" /></template>
        </el-input>
        <el-select v-model="status" placeholder="全部状态" clearable>
          <el-option label="正常" value="NORMAL" />
          <el-option label="已停用" value="DISABLED" />
          <el-option label="已注销" value="RETIRED" />
        </el-select>
        <div class="filter-bar-spacer" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>

      <el-table v-loading="loading" :data="filtered" style="width: 100%">
        <el-table-column label="空间" min-width="220">
          <template #default="{ row }">
            <strong>{{ row.roomName }}</strong>
            <p class="text-xs faint mt-8">{{ row.roomCode }}</p>
          </template>
        </el-table-column>
        <el-table-column label="位置" min-width="190">
          <template #default="{ row }">{{ row.campus }} · {{ row.building }} {{ row.floor }}F</template>
        </el-table-column>
        <el-table-column label="类型" width="130">
          <template #default="{ row }">{{ TYPE_LABELS[row.roomType] || row.roomType }}</template>
        </el-table-column>
        <el-table-column prop="capacity" label="容量" width="80" />
        <el-table-column label="归属" width="130">
          <template #default="{ row }">{{ row.departmentName || '全校统一开放' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <StatusTag :status="row.status" />
            <p v-if="row.statusReason" class="text-xs faint mt-8">{{ row.statusReason }}</p>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <el-button size="small" @click="openEdit(row)">编辑</el-button>
              <el-button size="small" @click="openOpening(row)">开放时间</el-button>
              <el-button v-if="row.status === 'NORMAL'" size="small" @click="changeStatus(row, 'DISABLED')">停用</el-button>
              <el-button v-else-if="row.status === 'DISABLED'" size="small" @click="changeStatus(row, 'NORMAL')">恢复</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </SurfaceCard>

    <el-dialog v-model="formVisible" :title="editing ? '编辑自习室' : '登记自习室'" width="620px">
      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
        <div class="form-grid">
          <el-form-item label="空间编号" prop="roomCode">
            <el-input v-model="form.roomCode" placeholder="如 HD-J1-A101" />
          </el-form-item>
          <el-form-item label="空间名称" prop="roomName">
            <el-input v-model="form.roomName" placeholder="如 第一教学楼 A101" />
          </el-form-item>
          <el-form-item label="校区" prop="campus">
            <el-input v-model="form.campus" placeholder="如 邯郸校区" />
          </el-form-item>
          <el-form-item label="楼宇" prop="building">
            <el-input v-model="form.building" placeholder="如 第一教学楼" />
          </el-form-item>
          <el-form-item label="楼层" prop="floor">
            <el-input-number v-model="form.floor" :min="1" :max="30" style="width: 100%" />
          </el-form-item>
          <el-form-item label="空间类型" prop="roomType">
            <el-select v-model="form.roomType" style="width: 100%">
              <el-option label="普通教室" value="CLASSROOM" />
              <el-option label="图书馆自习室" value="LIBRARY_STUDY" />
              <el-option label="其他自习空间" value="OTHER_STUDY" />
            </el-select>
          </el-form-item>
          <el-form-item label="容量（人）" prop="capacity">
            <el-input-number v-model="form.capacity" :min="1" :max="500" style="width: 100%" />
          </el-form-item>
          <el-form-item label="所属院系（留空为全校开放）">
            <el-select v-model="form.departmentId" placeholder="全校统一开放" clearable style="width: 100%">
              <el-option v-for="dept in departments" :key="dept.departmentId" :label="dept.departmentName" :value="dept.departmentId" />
            </el-select>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="formVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </template>
    </el-dialog>

    <el-drawer v-model="openingVisible" :title="`开放时间 · ${openingRoom?.roomName || ''}`" size="480px">
      <div class="opening-editor">
        <el-table :data="openingSlots" size="small">
          <el-table-column label="星期" width="80">
            <template #default="{ row }">{{ WEEKDAYS[row.weekday - 1] }}</template>
          </el-table-column>
          <el-table-column label="开放时间">
            <template #default="{ row }">
              <el-time-select v-model="openingDraft[row.id || row._key].open" start="06:00" step="00:30" end="23:00" size="small" style="width: 96px" />
              <span class="muted"> - </span>
              <el-time-select v-model="openingDraft[row.id || row._key].close" start="06:00" step="00:30" end="23:59" size="small" style="width: 96px" />
            </template>
          </el-table-column>
          <el-table-column width="60">
            <template #default="{ $index }">
              <button class="link-button danger" type="button" @click="openingSlots.splice($index, 1)">删除</button>
            </template>
          </el-table-column>
        </el-table>

        <div class="add-slot">
          <el-select v-model="newSlot.weekday" size="small" style="width: 96px">
            <el-option v-for="(day, index) in WEEKDAYS" :key="day" :label="day" :value="index + 1" />
          </el-select>
          <el-time-select v-model="newSlot.open" start="06:00" step="00:30" end="23:00" size="small" style="width: 96px" />
          <span class="muted">-</span>
          <el-time-select v-model="newSlot.close" start="06:00" step="00:30" end="23:59" size="small" style="width: 96px" />
          <el-button size="small" @click="addSlot">添加时段</el-button>
        </div>

        <div class="drawer-footer">
          <el-button @click="openingVisible = false">关闭</el-button>
          <el-button type="primary" :loading="savingOpening" @click="saveOpening">保存开放时间</el-button>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import {
  createRoom,
  listOpeningTimes,
  listRooms,
  replaceOpeningTimes,
  updateRoom,
  updateRoomStatus,
} from '@/api/d-space'
import { listDepartments } from '@/api/d-rbac'

const auth = useAuthStore()
const WEEKDAYS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const TYPE_LABELS = { CLASSROOM: '普通教室', LIBRARY_STUDY: '图书馆自习室', OTHER_STUDY: '其他自习空间' }

const loading = ref(false)
const saving = ref(false)
const savingOpening = ref(false)
const rooms = ref([])
const departments = ref([])
const keyword = ref('')
const status = ref('')

const formVisible = ref(false)
const editing = ref(null)
const formRef = ref()
const form = reactive({
  roomCode: '',
  roomName: '',
  campus: '',
  building: '',
  floor: 1,
  roomType: 'CLASSROOM',
  capacity: 40,
  departmentId: null,
})
const formRules = {
  roomCode: [{ required: true, message: '请输入空间编号', trigger: 'blur' }],
  roomName: [{ required: true, message: '请输入空间名称', trigger: 'blur' }],
  campus: [{ required: true, message: '请输入校区', trigger: 'blur' }],
  roomType: [{ required: true, message: '请选择空间类型', trigger: 'change' }],
  capacity: [{ required: true, message: '请输入容量', trigger: 'change' }],
}

const openingVisible = ref(false)
const openingRoom = ref(null)
const openingSlots = ref([])
const openingDraft = reactive({})
const newSlot = reactive({ weekday: 1, open: '08:00', close: '22:00' })

const filtered = computed(() => rooms.value.filter((room) => {
  if (status.value && room.status !== status.value) return false
  if (!keyword.value) return true
  return `${room.roomCode} ${room.roomName}`.toLowerCase().includes(keyword.value.toLowerCase())
}))

async function load() {
  loading.value = true
  try {
    const page = await listRooms({ size: 100, viewMode: 'ADMIN' })
    rooms.value = page.items || []
    if (!departments.value.length) {
      departments.value = (await listDepartments()).items || []
    }
  } catch (error) {
    ElMessage.error(error.message || '空间列表加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  Object.assign(form, { roomCode: '', roomName: '', campus: '', building: '', floor: 1, roomType: 'CLASSROOM', capacity: 40, departmentId: null })
  formVisible.value = true
}

function openEdit(row) {
  editing.value = row
  Object.assign(form, {
    roomCode: row.roomCode,
    roomName: row.roomName,
    campus: row.campus,
    building: row.building,
    floor: row.floor,
    roomType: row.roomType,
    capacity: row.capacity,
    departmentId: row.departmentId,
  })
  formVisible.value = true
}

async function save() {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (editing.value) await updateRoom(editing.value.id, { ...form })
    else await createRoom({ ...form })
    ElMessage.success(editing.value ? '空间信息已更新' : '空间登记成功')
    formVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function changeStatus(row, target) {
  try {
    let reason = ''
    if (target !== 'NORMAL') {
      const { value } = await ElMessageBox.prompt(`请填写${target === 'DISABLED' ? '停用' : '注销'}原因`, target === 'DISABLED' ? '停用空间' : '注销空间', {
        inputPlaceholder: '原因将写入操作审计',
        confirmButtonText: '确认',
        cancelButtonText: '返回',
      })
      reason = value
    } else {
      await ElMessageBox.confirm('确认恢复该空间？', '恢复空间', { confirmButtonText: '确认恢复', cancelButtonText: '返回' })
    }
    await updateRoomStatus(row.id, { status: target, reason })
    ElMessage.success('空间状态已更新')
    await load()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '状态更新失败')
  }
}

async function openOpening(row) {
  openingRoom.value = row
  openingVisible.value = true
  try {
    await reloadOpening(row.id)
  } catch (error) {
    ElMessage.error(error.message || '开放时间加载失败')
  }
}

async function reloadOpening(roomId) {
  const data = await listOpeningTimes(roomId)
  openingSlots.value = (data.items || []).map((slot) => ({ ...slot, _key: `slot-${slot.id}` }))
  for (const key of Object.keys(openingDraft)) delete openingDraft[key]
  for (const slot of openingSlots.value) {
    openingDraft[slot.id || slot._key] = {
      open: slot.openTime.slice(0, 5),
      close: slot.closeTime.slice(0, 5),
    }
  }
}

function addSlot() {
  if (newSlot.close <= newSlot.open) {
    ElMessage.warning('结束时间必须晚于开始时间')
    return
  }
  const key = `new-${Date.now()}`
  const slot = {
    _key: key,
    weekday: newSlot.weekday,
    openTime: `${newSlot.open}:00`,
    closeTime: `${newSlot.close}:00`,
    isEnabled: true,
  }
  openingSlots.value.push(slot)
  openingDraft[key] = { open: newSlot.open, close: newSlot.close }
}

async function saveOpening() {
  savingOpening.value = true
  try {
    const slots = openingSlots.value.map((slot) => ({
      weekday: slot.weekday,
      openTime: `${(openingDraft[slot.id || slot._key]?.open || slot.openTime.slice(0, 5))}:00`,
      closeTime: `${(openingDraft[slot.id || slot._key]?.close || slot.closeTime.slice(0, 5))}:00`,
      isEnabled: true,
    }))
    await replaceOpeningTimes(openingRoom.value.id, slots)
    ElMessage.success('开放时间已保存，M1 新预约将使用最新配置')
    openingVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error.message || '开放时间保存失败')
  } finally {
    savingOpening.value = false
  }
}

onMounted(load)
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
