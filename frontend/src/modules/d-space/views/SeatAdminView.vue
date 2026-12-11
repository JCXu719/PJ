<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 空间与座位主数据" title="座位主数据">
      <template #actions>
        <el-button type="primary" :disabled="!roomId" @click="openBatch">
          <AppIcon name="plus" />&nbsp;批量登记座位
        </el-button>
      </template>
    </PageHeader>

    <SurfaceCard title="座位列表" icon="grid" flush>
      <div class="filter-bar surface-body">
        <el-select v-model="roomId" placeholder="选择自习室" style="width: 260px" @change="loadSeats">
          <el-option v-for="room in rooms" :key="room.id" :label="room.roomName" :value="room.id" />
        </el-select>
        <el-select v-model="status" placeholder="全部状态" clearable style="width: 150px">
          <el-option label="正常" value="NORMAL" />
          <el-option label="已停用" value="DISABLED" />
          <el-option label="已注销" value="RETIRED" />
        </el-select>
        <el-checkbox v-model="socketOnly">仅看带插座</el-checkbox>
        <div class="filter-bar-spacer" />
        <span class="text-xs faint">共 {{ filteredSeats.length }} 个座位</span>
      </div>

      <el-table v-loading="loading" :data="filteredSeats" style="width: 100%">
        <el-table-column prop="seatNo" label="座位编号" width="120" />
        <el-table-column label="固定插座" width="110">
          <template #default="{ row }">{{ row.hasFixedSocket ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column label="导轨插座" width="110">
          <template #default="{ row }">{{ row.hasTrackSocket ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="状态说明" min-width="180">
          <template #default="{ row }">{{ row.statusReason || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <div class="inline-actions">
              <el-button size="small" @click="openEdit(row)">编辑属性</el-button>
              <el-button v-if="row.status === 'NORMAL'" size="small" @click="changeStatus(row, 'DISABLED')">停用</el-button>
              <el-button v-else-if="row.status === 'DISABLED'" size="small" @click="changeStatus(row, 'NORMAL')">恢复</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <EmptyState v-if="!loading && !filteredSeats.length" text="该自习室暂无座位数据" icon="seat" />
    </SurfaceCard>

    <el-dialog v-model="batchVisible" title="批量登记座位" width="480px">
      <el-form :model="batch" label-position="top">
        <el-form-item label="座位编号前缀">
          <el-input v-model="batch.prefix" placeholder="留空则从当前最大编号继续，如 A-" />
        </el-form-item>
        <el-form-item label="起始编号">
          <el-input-number v-model="batch.start" :min="1" :max="999" style="width: 100%" />
        </el-form-item>
        <el-form-item label="数量">
          <el-input-number v-model="batch.count" :min="1" :max="40" style="width: 100%" />
        </el-form-item>
        <el-checkbox v-model="batch.hasFixedSocket">默认带固定插座</el-checkbox>
        <el-checkbox v-model="batch.hasTrackSocket" class="ml-16">默认带导轨插座</el-checkbox>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="batchVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitBatch">确认登记</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" title="编辑座位属性" width="420px">
      <el-form label-position="top">
        <el-form-item :label="`座位 ${editing?.seatNo} · 插座属性`">
          <el-checkbox v-model="editForm.hasFixedSocket">固定插座</el-checkbox>
          <el-checkbox v-model="editForm.hasTrackSocket">移动导轨插座</el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="editVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="saveEdit">保存</el-button>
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
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { batchCreateSeats, listRooms, listSeats, updateSeat, updateSeatStatus } from '@/api/d-space'

const rooms = ref([])
const seats = ref([])
const roomId = ref(null)
const status = ref('')
const socketOnly = ref(false)
const loading = ref(false)
const saving = ref(false)

const batchVisible = ref(false)
const batch = reactive({ prefix: '', start: 1, count: 10, hasFixedSocket: true, hasTrackSocket: false })

const editVisible = ref(false)
const editing = ref(null)
const editForm = reactive({ hasFixedSocket: false, hasTrackSocket: false })

const filteredSeats = computed(() => seats.value.filter((seat) => {
  if (status.value && seat.status !== status.value) return false
  if (socketOnly.value && !seat.hasFixedSocket && !seat.hasTrackSocket) return false
  return true
}))

async function loadSeats() {
  if (!roomId.value) return
  loading.value = true
  try {
    const data = await listSeats(roomId.value)
    seats.value = data.items || []
  } catch (error) {
    ElMessage.error(error.message || '座位数据加载失败')
  } finally {
    loading.value = false
  }
}

async function load() {
  try {
    const page = await listRooms({ size: 100, viewMode: 'ADMIN' })
    rooms.value = page.items || []
    roomId.value = roomId.value || rooms.value[0]?.id || null
    await loadSeats()
  } catch (error) {
    ElMessage.error(error.message || '自习室数据加载失败')
  }
}

function openBatch() {
  const maxNo = seats.value.reduce((max, seat) => Math.max(max, Number(seat.seatNo) || 0), 0)
  Object.assign(batch, { prefix: '', start: maxNo + 1, count: 10, hasFixedSocket: true, hasTrackSocket: false })
  batchVisible.value = true
}

async function submitBatch() {
  saving.value = true
  try {
    const list = Array.from({ length: batch.count }, (_, index) => {
      const no = String(batch.start + index).padStart(3, '0')
      return {
        seatNo: `${batch.prefix}${no}`,
        hasFixedSocket: batch.hasFixedSocket,
        hasTrackSocket: batch.hasTrackSocket,
      }
    })
    await batchCreateSeats(roomId.value, list)
    ElMessage.success(`已登记 ${list.length} 个座位`)
    batchVisible.value = false
    await loadSeats()
  } catch (error) {
    ElMessage.error(error.message || '批量登记失败')
  } finally {
    saving.value = false
  }
}

function openEdit(row) {
  editing.value = row
  editForm.hasFixedSocket = row.hasFixedSocket
  editForm.hasTrackSocket = row.hasTrackSocket
  editVisible.value = true
}

async function saveEdit() {
  saving.value = true
  try {
    await updateSeat(editing.value.id, { ...editForm })
    ElMessage.success('座位属性已更新')
    editVisible.value = false
    await loadSeats()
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
      const { value } = await ElMessageBox.prompt('请填写停用原因，将写入操作审计。', '停用座位', {
        inputPlaceholder: '例如：插座线路检修',
        confirmButtonText: '确认停用',
        cancelButtonText: '返回',
      })
      reason = value
    }
    await updateSeatStatus(row.id, { status: target, reason })
    ElMessage.success('座位状态已更新')
    await loadSeats()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '状态更新失败')
  }
}

onMounted(load)
</script>
