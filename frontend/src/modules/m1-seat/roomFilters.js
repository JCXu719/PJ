export function matchesLocation(room, campus, building, floor) {
  return (!campus || room.campus === campus) && (!building || room.building === building)
    && (floor == null || floor === '' || room.floor === floor)
}

export function locationOptions(rooms, key) {
  return [...new Set(rooms.map(room => room[key]).filter(v => v != null && v !== ''))]
    .sort((a, b) => String(a).localeCompare(String(b), 'zh-CN', { numeric: true }))
}
