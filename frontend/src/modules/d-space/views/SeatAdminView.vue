<template>
  <div>
    <PageHeader eyebrow="D 公共层 · 空间与座位主数据" title="座位主数据">
      <template #actions>
        <el-button :disabled="!canCreate" @click="openEdit(null)">登记座位</el-button>
        <el-button type="primary" :disabled="!canCreate" @click="openBatch">
          <AppIcon name="plus" />&nbsp;批量登记座位
        </el-button>
      </template>
    </PageHeader>

    <SurfaceCard title="座位列表" icon="grid" flush>
      <div class="filter-bar surface-body">
        <el-select v-model="roomId" filterable :disabled="saving || roomsLoading" :loading="roomsLoading" placeholder="选择自习室" style="width: 260px">
          <el-option v-for="room in rooms" :key="room.id" :label="room.roomName + ' · ' + room.roomCode + (room.status === 'RETIRED' ? '（已注销）' : '')" :value="room.id" />
        </el-select>
        <el-select v-model="status" placeholder="全部状态" clearable style="width: 150px">
          <el-option label="正常" value="NORMAL" />
          <el-option label="已停用" value="DISABLED" />
          <el-option label="已注销" value="RETIRED" />
        </el-select>
        <el-input v-model="seatNo" maxlength="32" placeholder="按座位编号查找" clearable style="width: 170px">
          <template #prefix><AppIcon name="search" size="sm" /></template>
        </el-input>
        <el-select v-model="socketFilter" placeholder="全部插座" clearable style="width: 145px">
          <el-option label="任一插座" value="ANY" />
          <el-option label="有固定插座" value="FIXED" />
          <el-option label="有导轨插座" value="TRACK" />
        </el-select>
        <div class="filter-bar-spacer" />
        <span class="text-xs faint">{{ result ? `共 ${total} 个座位` : '' }}</span>
        <el-button v-if="hasFilters" :disabled="saving || loading" @click="resetFilters">重置</el-button>
        <el-button :disabled="saving" :loading="roomsLoading || loading" @click="loadRooms">刷新</el-button>
      </div>
      <el-alert v-if="room?.status === 'RETIRED'" type="info" show-icon :closable="false"
        class="retired-banner" title="当前空间已注销，仅支持查看历史座位记录，不可新增座位" />
      <el-alert v-if="roomsError || error" type="error" :closable="false"
        :title="roomsError ? '空间列表加载失败：' + roomsError : '座位加载失败：' + error" />
      <EmptyState v-else-if="rooms && !rooms.length" text="暂无可管理空间" icon="building" />
      <el-table v-else v-loading="loading || roomsLoading" :data="rows" style="width: 100%">
        <el-table-column prop="seatNo" label="座位编号" width="120" />
        <el-table-column label="固定插座" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.hasFixedSocket ? 'success' : 'info'" effect="light">
              {{ row.hasFixedSocket ? '有' : '无' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="导轨插座" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.hasTrackSocket ? 'primary' : 'info'" effect="light">
              {{ row.hasTrackSocket ? '有' : '无' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="状态说明" min-width="180">
          <template #default="{ row }">{{ row.statusReason || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <div v-if="row.status !== 'RETIRED'" class="inline-actions">
              <el-button :disabled="saving" size="small" @click="openEdit(row)">编辑属性</el-button>
              <el-button v-if="row.status === 'NORMAL'" size="small" @click="changeStatus(row, 'DISABLED')">停用</el-button>
              <el-button v-else-if="row.status === 'DISABLED'" size="small" @click="changeStatus(row, 'NORMAL')">恢复</el-button>
              <el-button v-if="globalAccess" size="small" type="danger" plain @click="changeStatus(row, 'RETIRED')">注销</el-button>
            </div>
            <span v-else class="faint">已注销</span>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="result" class="surface-body" layout="total, prev, pager, next"
        :current-page="page" :page-size="size" :total="total" @current-change="changePage" />
    </SurfaceCard>

    <el-dialog :before-close="closeDialog" v-model="batchVisible" title="批量登记座位" width="480px">
      <el-form :disabled="saving" :model="batch" label-position="top">
        <el-form-item label="座位编号前缀">
          <el-input v-model="batch.prefix" placeholder="可留空，如 A-" />
        </el-form-item>
        <el-form-item label="起始编号">
          <el-input v-model="batch.start" inputmode="numeric" placeholder="必填，如 001，保留前导零" />
        </el-form-item>
        <el-form-item label="数量">
          <el-input-number v-model="batch.count" :min="1" :max="200" step-strictly style="width: 100%" />
        </el-form-item>
        <el-checkbox v-model="batch.hasFixedSocket">默认带固定插座</el-checkbox>
        <el-checkbox v-model="batch.hasTrackSocket" class="ml-16">默认带导轨插座</el-checkbox>
        <div class="batch-preview" :class="{ 'batch-preview-error': !batchPreview.valid && batch.start }">
          <template v-if="batchPreview.valid">
            <span class="text-xs faint">即将生成 {{ batchPreview.total }} 个座位：</span>
            <span class="preview-codes">
              {{ batchPreview.truncated
                ? `${batchPreview.samples.slice(0, 3).join('、')} … ${batchPreview.samples[3]}`
                : batchPreview.samples.join('、') }}
            </span>
          </template>
          <span v-else class="text-xs">{{ batchPreview.message }}</span>
        </div>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="saving" @click="batchVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitBatch">确认登记</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog :before-close="closeDialog" v-model="editVisible" :title="editing ? '编辑座位属性' : '登记座位'" width="420px">
      <el-form :disabled="saving" label-position="top">
        <el-form-item label="座位编号" required>
          <el-input v-model="editForm.seatNo" placeholder="最多 32 个字符，可保留前导零" />
        </el-form-item>
        <el-form-item label="插座属性">
          <el-checkbox v-model="editForm.hasFixedSocket">固定插座</el-checkbox>
          <el-checkbox v-model="editForm.hasTrackSocket">移动导轨插座</el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="saving" @click="editVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="saveEdit">保存</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, inject, onMounted, reactive, ref, watch } from 'vue'
import { routeLocationKey } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import SurfaceCard from '@/components/SurfaceCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { batchCreateSeats, createSeat, listRooms, listSeats, updateSeat, updateSeatStatus } from '@/api/d-space'
import { batchPayload, collectPages, hasGlobalAccess, previewBatchSeats, seatPayload } from '../model'
import { confirmStatus, useQuery, useSave } from '../admin'

const route = inject(routeLocationKey, null)
const auth = useAuthStore()
const globalAccess = computed(() => hasGlobalAccess(auth.user?.roles))
const { saving, save } = useSave()
const { data: rooms, loading: roomsLoading, error: roomsError, run: queryRooms } = useQuery()
const { data: result, loading, error, run: querySeats, reset } = useQuery()
const roomId = ref(null)
const room = computed(() => rooms.value?.find(item => item.id === roomId.value))
const canCreate = computed(() => !!room.value && room.value.status !== 'RETIRED' && !saving.value)
const status = ref('')
const seatNo = ref('')
const socketFilter = ref('')
const socketOnly = computed({
  get: () => socketFilter.value === 'ANY',
  set: value => { socketFilter.value = value ? 'ANY' : '' },
})
const hasFilters = computed(() => Boolean(status.value || seatNo.value || socketFilter.value))
const page = ref(1)
const size = 20
const total = computed(() => result.value?.total ?? 0)
const rows = computed(() => {
  const items = result.value?.items || []
  return socketFilter.value === 'ANY' ? items.slice((page.value - 1) * size, page.value * size) : items
})

function resetFilters() {
  status.value = ''
  seatNo.value = ''
  socketFilter.value = ''
}

function loadRooms() {
  const queryRoomId = Number(route?.query?.roomId)
  const selected = roomId.value ?? (Number.isInteger(queryRoomId) && queryRoomId > 0 ? queryRoomId : null)
  roomId.value = null
  reset()
  return queryRooms(async current => {
    const items = await collectPages((page, size) => listRooms({ viewMode: 'ADMIN', page, size }), current)
    if (current()) roomId.value = items.find(r => r.id === selected)?.id ?? items[0]?.id ?? null
    return items
  })
}

function loadSeats() {
  const id = roomId.value
  if (!id) return reset()
  const params = {
    viewMode: 'ADMIN',
    status: status.value || undefined,
    seatNo: seatNo.value.trim() || undefined,
    hasFixedSocket: socketFilter.value === 'FIXED' ? true : undefined,
    hasTrackSocket: socketFilter.value === 'TRACK' ? true : undefined,
  }
  return querySeats(async current => {
    if (socketFilter.value !== 'ANY') return listSeats(id, { ...params, page: page.value, size })
    // 后端双条件为 AND，任一插座须按服务端顺序跨页筛选，再对结果分页。
    const all = await collectPages((page, size) => listSeats(id, { ...params, page, size }), current)
    const items = all.filter(item => item.hasFixedSocket || item.hasTrackSocket)
    return { items, total: items.length }
  })
}

function changePage(next) {
  page.value = next
  if (socketFilter.value !== 'ANY') return loadSeats()
}

watch([roomId, status, seatNo, socketFilter], () => {
  page.value = 1
  loadSeats()
}, { flush: 'sync' })
onMounted(loadRooms)

const batchVisible = ref(false)
const batch = reactive({})
const batchPreview = computed(() => previewBatchSeats(batch))
const editVisible = ref(false)
const editing = ref(null)
const editForm = reactive({})

function closeDialog(done) {
  if (!saving.value) done()
}

function openBatch() {
  Object.assign(batch, { prefix: '', start: '', count: 10, hasFixedSocket: true, hasTrackSocket: false })
  batchVisible.value = true
}

function submitBatch() {
  if (!canCreate.value) return
  return save(() => batchCreateSeats(roomId.value, batchPayload(batch)), '座位已批量登记', () => {
    batchVisible.value = false
    return loadSeats()
  })
}

function openEdit(row) {
  editing.value = row
  Object.assign(editForm, row ? seatPayload(row) : { seatNo: '', hasFixedSocket: false, hasTrackSocket: false })
  editVisible.value = true
}

function saveEdit() {
  const id = editing.value?.id
  if (!id && !canCreate.value) return
  return save(() => {
    const body = seatPayload(editForm)
    return id ? updateSeat(id, body) : createSeat(roomId.value, body)
  }, id ? '座位属性已更新' : '座位已登记', () => {
    editVisible.value = false
    return loadSeats()
  })
}

function changeStatus(row, target) {
  return save(async () => {
    const body = await confirmStatus('座位 ' + row.seatNo, target)
    await updateSeatStatus(row.id, body)
  }, '座位状态已更新', () => {
    page.value = 1
    return loadSeats()
  })
}
</script>

<style scoped>
.retired-banner {
  margin: 0 20px 12px;
  width: auto;
}

.batch-preview {
  margin-top: 14px;
  padding: 10px 12px;
  border: 1px dashed var(--line-strong, #cbd5e1);
  border-radius: 8px;
  background: var(--surface-muted, #f8fafc);
  line-height: 1.5;
}

.batch-preview-error {
  border-color: var(--el-color-danger-light-5);
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
}

.preview-codes {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 13px;
  font-weight: 600;
}
</style>
