export function apiErrorMessage(error, fallback = '请求失败') {
  const details = (error?.fieldErrors || [])
    .map((item) => item?.message)
    .filter(Boolean)
  if (details.length) return details.join('；')
  return error?.message || fallback
}
