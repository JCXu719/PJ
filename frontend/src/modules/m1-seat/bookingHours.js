// Use campus time even when the browser is in a different time zone.
export function campusClock(now = new Date()) {
  const local = new Date(now.getTime() + 8 * 3600000)
  const dates = [0, 1, 2].map(n => new Date(local.getTime() + n * 86400000).toISOString().slice(0, 10))
  return { dates, time: local.toISOString().slice(11, 19) }
}

export const weekday = date => new Date(date + 'T00:00:00Z').getUTCDay() || 7
const seconds = t => t.length === 5 ? t + ':00' : t
const hour = h => String(h).padStart(2, '0') + ':00'

// Mirror M1ReservationService.isWithinOpeningTimes, including second-level gaps.
export function windows(slots, date) {
  const intervals = (slots || []).filter(s => s.isEnabled && s.weekday === weekday(date))
    .map(s => [seconds(s.openTime), seconds(s.closeTime)])
    .sort(([a], [b]) => a.localeCompare(b))
  const result = []
  for (const [from, to] of intervals) {
    const last = result.at(-1)
    if (!last || last[1] < from) result.push([from, to])
    else if (last[1] < to) last[1] = to
  }
  return result
}

export function choices(slots, date, clock) {
  const result = {}
  if (!clock.dates.includes(date)) return result
  const periods = windows(slots, date)
  for (let h = 0; h < 23; h++) {
    const start = hour(h)
    if (date === clock.dates[0] && seconds(start) < clock.time) continue
    const period = periods.find(([from, to]) => from <= seconds(start) && seconds(start) < to)
    if (!period) continue
    for (let j = h + 1; j <= Math.min(h + 4, 23) && seconds(hour(j)) <= period[1]; j++) {
      (result[start] ??= []).push(hour(j))
    }
  }
  return result
}
