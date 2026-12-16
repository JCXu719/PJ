export function hasGlobalAccess(roles = []) {
  return roles.some(role => ['SUPER_ADMIN', 'OPERATION_ADMIN'].includes(role.roleCode)
    && role.scopeType === 'GLOBAL' && role.scopeRefId == null)
}

export function roomPayload(room) {
  const { roomCode, roomName, campus, building, floor, roomType, departmentId, capacity } = room
  return {
    roomCode, roomName, campus, building: building ?? null,
    floor: floor ?? null, roomType, departmentId: departmentId ?? null, capacity,
  }
}

export function seatPayload({ seatNo, hasFixedSocket, hasTrackSocket }) {
  if (!seatNo?.trim() || [...seatNo].length > 32) throw new Error('座位编号不能为空白且不能超过 32 个字符')
  return { seatNo, hasFixedSocket, hasTrackSocket }
}

export function batchPayload({ prefix, start, count, hasFixedSocket, hasTrackSocket }) {
  if (!/^\d{1,32}$/.test(start)) throw new Error('请指定 1～32 位数字作为起始编号')
  if (!Number.isInteger(count) || count < 1 || count > 200) throw new Error('登记数量须为 1～200 的整数')
  return Array.from({ length: count }, (_, index) => {
    const number = String(BigInt(start) + BigInt(index)).padStart(start.length, '0')
    return seatPayload({ seatNo: prefix + number, hasFixedSocket, hasTrackSocket })
  })
}

export function previewBatchSeats({ prefix = '', start = '', count = 1, hasFixedSocket = false, hasTrackSocket = false }) {
  if (!start) return { valid: false, message: '请输入起始编号以预览生成结果（如 001）' }
  try {
    const items = batchPayload({ prefix, start, count, hasFixedSocket, hasTrackSocket })
    const seatNos = items.map(item => item.seatNo)
    const truncated = seatNos.length > 4
    const samples = truncated ? [...seatNos.slice(0, 3), seatNos.at(-1)] : seatNos
    return { valid: true, total: seatNos.length, samples, truncated }
  } catch (error) {
    return { valid: false, message: error.message }
  }
}

export function slotPayload({ weekday, openTime, closeTime, isEnabled }) {
  return { weekday, openTime, closeTime, isEnabled }
}

export function sortOpeningSlots(slots) {
  return [...slots].sort((a, b) => a.weekday - b.weekday
    || a.openTime.localeCompare(b.openTime)
    || a.closeTime.localeCompare(b.closeTime))
}

export function presetOpeningSlots(existing, weekdays, openTime = '08:00:00', closeTime = '22:00:00') {
  const occupied = new Set(existing.map(slot => slot.weekday))
  const added = weekdays
    .filter(day => !occupied.has(day))
    .map(weekday => ({ weekday, openTime, closeTime, isEnabled: true }))
  return { slots: sortOpeningSlots([...existing, ...added]), addedCount: added.length }
}

const time = /^(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d$/

export function slotError(slots) {
  const seen = new Set()
  for (const [i, slot] of slots.entries()) {
    const { weekday, openTime, closeTime, isEnabled } = slot
    const invalid = (field, message, code = 'VALIDATION_ERROR') => ({
      status: 400, code, field: `slots[${i}].${field}`, message: `第 ${i + 1} 条时段：${message}`,
    })
    if (!Number.isInteger(weekday) || weekday < 1 || weekday > 7) return invalid('weekday', '星期应为 1～7')
    if (typeof isEnabled !== 'boolean') return invalid('isEnabled', '启用状态必须是布尔值')
    for (const field of ['openTime', 'closeTime']) {
      if (typeof slot[field] !== 'string' || !time.test(slot[field])) return invalid(field, '时间格式须为 HH:mm:ss')
    }
    if (closeTime <= openTime) return invalid('closeTime', '结束时间必须晚于开始时间', 'OPENING_TIME_INVALID_RANGE')
    const key = [weekday, openTime, closeTime].join('/')
    if (seen.has(key)) return { status: 409, code: 'OPENING_TIME_DUPLICATE', message: '同一天不能重复登记相同时段' }
    seen.add(key)
  }
  const enabled = slots.filter(slot => slot.isEnabled)
    .sort((a, b) => a.weekday - b.weekday || a.openTime.localeCompare(b.openTime))
  if (enabled.some((slot, i) => i && slot.weekday === enabled[i - 1].weekday && slot.openTime < enabled[i - 1].closeTime)) {
    return { status: 409, code: 'OPENING_TIME_OVERLAP', message: '同一天的启用时段不能重叠' }
  }
}

// 仅选择器和“任一插座”需要跨页收集。使用首屏总数限定请求次数，过期时立即停止。
export async function collectPages(fetchPage, current = () => true) {
  const first = await fetchPage(1, 100)
  const pages = Math.ceil(first.total / first.size)
  if (!Number.isSafeInteger(pages) || first.size < 1) throw new Error('分页信息异常')
  const items = [...first.items]
  for (let page = 2; page <= pages && current(); page++) {
    const next = await fetchPage(page, first.size)
    if (next.page !== page || next.total !== first.total) throw new Error('列表发生变化，请刷新重试')
    items.push(...next.items)
  }
  if (current() && new Set(items.map(item => item.id)).size !== first.total) throw new Error('列表不完整，请刷新重试')
  return items
}
