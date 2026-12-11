const pad = (n) => String(n).padStart(2, '0')

export function fmtDate(value) {
  const d = value instanceof Date ? value : new Date(value)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

export function fmtDateTime(value) {
  const d = value instanceof Date ? value : new Date(value)
  return `${fmtDate(d)} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

export function addDays(base, n) {
  const d = new Date(base)
  d.setDate(d.getDate() + n)
  return d
}

export function todayAt(offset = 0) {
  return fmtDate(addDays(new Date(), offset))
}

export function weekdayLabel(value) {
  const names = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return names[new Date(value).getDay()]
}

export function monthDayLabel(value) {
  const d = new Date(value)
  return `${d.getMonth() + 1}月${d.getDate()}日`
}

export function hourNow() {
  return new Date().getHours()
}

export function timeOptions(start = 7, end = 22) {
  const result = []
  for (let h = start; h <= end; h += 1) result.push(`${pad(h)}:00`)
  return result
}

export function isPastTime(dateStr, timeStr) {
  const now = new Date()
  const target = new Date(`${dateStr}T${timeStr}:00`)
  return target.getTime() < now.getTime()
}
