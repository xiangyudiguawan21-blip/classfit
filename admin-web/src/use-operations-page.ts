import { onMounted, onUnmounted, reactive, ref, shallowRef } from 'vue'
import { ApiError, errorMessage } from './api/client'
import type { Page } from './api/courses'
import type { PageParams } from './api/operations'
import { useSessionStore } from './stores/session'

export function useOperationsPage<T>(
  read: (token: string, params: PageParams, signal: AbortSignal) => Promise<Page<T>>,
  initial: Record<string, string>,
) {
  const session = useSessionStore()
  const filters = reactive({ ...initial })
  const page = ref(1)
  const result = shallowRef<Page<T>>()
  const loading = ref(true)
  const listError = ref('')
  const filterError = ref('')
  const feedback = ref('')
  const writeError = ref('')
  const busy = ref(false)
  let applied: PageParams = {}
  let controller: AbortController | undefined
  let active = true

  async function load(target = page.value) {
    const token = session.token
    if (!active || !token) return
    controller?.abort()
    controller = new AbortController()
    const { signal } = controller
    loading.value = true
    page.value = target
    result.value = undefined
    listError.value = ''
    try {
      const data = await read(token, { ...applied, page: target, pageSize: 10 }, signal)
      if (signal.aborted) return
      if (target > Math.max(1, data.pages)) {
        await load(Math.max(1, data.pages))
        return
      }
      result.value = data
    } catch (error) {
      if (!signal.aborted) listError.value = errorMessage(error)
    } finally {
      if (!signal.aborted) loading.value = false
    }
  }

  function search() {
    filterError.value = ''
    const params = Object.fromEntries(Object.entries(filters).map(([key, value]) => [key, value.trim()]).filter(([, value]) => value))
    if (['courseId', 'coachId'].some((key) => params[key] && !validId(params[key]))) {
      filterError.value = '课程 ID 和教练 ID 须为有效的数字编号。'
      return
    }
    applied = params
    void load(1)
  }

  function clear() {
    Object.assign(filters, initial)
    search()
  }

  async function write(operation: (token: string) => Promise<string>, close: () => void, target?: number) {
    const token = session.token
    if (!token || busy.value) return
    busy.value = true
    feedback.value = ''
    writeError.value = ''
    try {
      feedback.value = await operation(token)
      close()
      await load(target)
    } catch (error) {
      if (error instanceof ApiError && error.code === 1208) {
        close()
        await load()
        writeError.value = error.message + ' 请核对刷新后的列表再操作。'
      } else if (!(error instanceof ApiError) || error.code === -1) {
        close()
        await load()
        writeError.value = '暂未确认操作结果。请核对刷新后的列表再操作。'
      } else {
        writeError.value = errorMessage(error)
      }
    } finally {
      busy.value = false
    }
  }

  onMounted(search)
  onUnmounted(() => { active = false; controller?.abort() })
  return { filters, page, result, loading, listError, filterError, feedback, writeError, busy, load, search, clear, write }
}

export function validId(value: string) {
  return /^[1-9][0-9]{0,18}$/.test(value) && (value.length < 19 || value <= '9223372036854775807')
}

export function integerIn(value: unknown, min: number, max: number): value is number {
  return typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max
}
