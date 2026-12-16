import { onScopeDispose, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { apiErrorMessage } from '@/utils/apiError'

export function errorText(error) {
  const message = apiErrorMessage(error)
  return error?.code ? `${message}（${error.code}）` : message
}

// 同一视图的后发请求接管数据、错误和 loading，旧请求不能写回。
export function useQuery() {
  const data = ref(null)
  const loading = ref(false)
  const error = ref('')
  let version = 0
  function reset() {
    version++
    data.value = null
    error.value = ''
    loading.value = false
  }
  onScopeDispose(reset)
  async function run(fetch) {
    reset()
    const id = version
    const current = () => id === version
    loading.value = true
    try {
      const result = await fetch(current)
      if (current()) data.value = result
    } catch (cause) {
      if (current()) error.value = errorText(cause)
    } finally {
      if (current()) loading.value = false
    }
  }
  return { data, loading, error, run, reset }
}

export function useSave() {
  const saving = ref(false)
  async function save(write, message, after) {
    if (saving.value) return
    saving.value = true
    try {
      await write()
    } catch (error) {
      if (error !== 'cancel' && error !== 'close') ElMessage.error(errorText(error))
      saving.value = false
      return
    }
    try {
      ElMessage.success(message)
      await after()
    } catch (error) {
      ElMessage.warning('操作已成功，刷新失败：' + errorText(error))
    } finally {
      saving.value = false
    }
  }
  return { saving, save }
}

export async function confirmStatus(name, status) {
  const options = { cancelButtonText: '取消', type: 'warning' }
  if (status === 'NORMAL') {
    await ElMessageBox.confirm(`确认恢复「${name}」的基础状态？`, '恢复', options)
    return { status }
  }
  const retire = status === 'RETIRED'
  const action = retire ? '注销' : '停用'
  const { value } = await ElMessageBox.prompt(`请填写「${name}」的${action}原因`, action, {
    ...options,
    inputValidator: text => (text?.trim() && [...text].length <= 255) || '请填写非空白原因，最多 255 个字符',
  })
  if (retire) {
    await ElMessageBox.confirm(`「${name}」注销后不可恢复，确定继续？`, '确认注销', {
      ...options, confirmButtonText: '确认永久注销',
    })
  }
  return { status, reason: value }
}
