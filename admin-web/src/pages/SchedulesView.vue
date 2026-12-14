<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, shallowRef } from 'vue'
import { ElButton } from 'element-plus'
import { ApiError, errorMessage } from '../api/client'
import type { Page } from '../api/courses'
import { schedulesApi, scheduleLabels, type ScheduleDraft, type ScheduleEdit, type ScheduleFilter, type ScheduleOptions, type ScheduleRow, type ScheduleStatus, type ScheduleTransition } from '../api/schedules'
import { readServerTime, shanghaiEpoch } from '../schedule-time'
import { useSessionStore } from '../stores/session'
import PanelState from '../components/PanelState.vue'
import ScheduleEditor from '../components/ScheduleEditor.vue'
import ScheduleStatusDialog from '../components/ScheduleStatusDialog.vue'
import StatusBadge from '../components/StatusBadge.vue'

const session = useSessionStore()
const pageSize = 10
const emptyFilters = () => ({ venueId: '', courseId: '', coachId: '', date: '', status: '' })
const filters = reactive(emptyFilters())
const applied = ref<ScheduleFilter>({})
const page = ref(1)
const results = shallowRef<Page<ScheduleRow>>()
const options = shallowRef<ScheduleOptions>()
const listLoading = ref(true)
const listError = ref('')
const optionsLoading = ref(false)
const optionsError = ref('')
const clockError = ref('')
const serverNow = ref<number>()
const saving = ref(false)
const actionError = ref('')
const feedback = ref<{ text: string; error?: boolean }>()
const editor = shallowRef<{ row?: ScheduleRow }>()
const transition = shallowRef<{ row: ScheduleRow; status: ScheduleTransition }>()
const tones = ['pending', 'good', 'pending', 'neutral', 'bad'] as const
const lifecycle = new AbortController()
let listRequest: AbortController | undefined
let clock: Awaited<ReturnType<typeof readServerTime>> | undefined
let timer: ReturnType<typeof setInterval> | undefined

const optionFilters = computed(() => options.value ? [
  { key: 'venueId' as const, label: '场馆', values: options.value.venues },
  { key: 'courseId' as const, label: '课程', values: options.value.courses },
  { key: 'coachId' as const, label: '教练', values: options.value.coaches },
] : [])

function updateClock() {
  if (clock) serverNow.value = clock.millis + performance.now() - clock.sampledAt
}

async function syncClock() {
  clockError.value = ''
  try {
    clock = await readServerTime(lifecycle.signal)
    updateClock()
  } catch (error) {
    if (!lifecycle.signal.aborted) clockError.value = errorMessage(error)
    throw error
  }
}

async function loadOptions() {
  if (!session.token || optionsLoading.value) return
  optionsLoading.value = true
  optionsError.value = ''
  try {
    options.value = await schedulesApi.options(session.token, lifecycle.signal)
  } catch (error) {
    if (!lifecycle.signal.aborted) optionsError.value = errorMessage(error)
  } finally {
    optionsLoading.value = false
  }
}

async function load() {
  if (!session.token || lifecycle.signal.aborted) return
  listRequest?.abort()
  const current = new AbortController()
  listRequest = current
  listLoading.value = true
  listError.value = ''
  try {
    const next = await schedulesApi.page(session.token, { ...applied.value, page: page.value, pageSize }, current.signal)
    if (current.signal.aborted) return
    const last = Math.max(1, next.pages)
    if (page.value > last) {
      page.value = last
      await load()
    } else {
      results.value = next
    }
  } catch (error) {
    if (!current.signal.aborted) {
      results.value = undefined
      listError.value = errorMessage(error)
    }
  } finally {
    if (!current.signal.aborted) listLoading.value = false
  }
}

function search() {
  applied.value = {
    venueId: filters.venueId || undefined, courseId: filters.courseId || undefined,
    coachId: filters.coachId || undefined, date: filters.date || undefined,
    status: filters.status === '' ? undefined : Number(filters.status) as ScheduleStatus,
  }
  page.value = 1
  feedback.value = undefined
  void load()
}

function clear() {
  Object.assign(filters, emptyFilters())
  search()
}

function turnPage(next: number) {
  page.value = next
  void load()
}

function future(row: ScheduleRow) {
  return serverNow.value !== undefined && shanghaiEpoch(row.startTime) > serverNow.value
}

function openEditor(row?: ScheduleRow) {
  editor.value = { row }
  actionError.value = ''
}

function openTransition(row: ScheduleRow, status: ScheduleTransition) {
  transition.value = { row, status }
  actionError.value = ''
}

function close() {
  if (!saving.value) {
    editor.value = undefined
    transition.value = undefined
  }
}

function finish(text: string, error = false) {
  editor.value = undefined
  transition.value = undefined
  feedback.value = { text, error }
  return load()
}

function handleWriteError(error: unknown, sent: boolean) {
  if (error instanceof ApiError && error.code === 1208) {
    return finish('场次版本已变化。请核对刷新后的场次，再重新操作。', true)
  }
  if (sent && (!(error instanceof ApiError) || error.code === -1)) {
    return finish('操作结果待确认。请核对列表中的场次及状态后再操作。', true)
  }
  actionError.value = errorMessage(error)
}

async function save(draft: ScheduleDraft) {
  const token = session.token
  const current = editor.value
  if (!token || !current || saving.value) return
  saving.value = true
  actionError.value = ''
  let sent = false
  try {
    const row = current.row
    const { coachId, startTime, endTime, saleTime, capacity, price } = draft
    const fields = { coachId, startTime, endTime, saleTime, capacity, price }
    const start = shanghaiEpoch(startTime)
    const end = shanghaiEpoch(endTime)
    const sale = shanghaiEpoch(saleTime)
    if (!(sale < start && start < end)) throw new ApiError(-2, '开售时间、开课时间和下课时间须依次递增。')
    if (!Number.isInteger(capacity) || capacity < Math.max(1, row?.bookedCount ?? 0) || capacity > 200) {
      throw new ApiError(-2, '容量须为 1 至 200 的整数，且不得低于已预约人数。')
    }
    if (!Number.isFinite(price) || price < 0) throw new ApiError(-2, '请输入非负场次单价，最多两位小数。')
    const time = await readServerTime(lifecycle.signal)
    if (start <= time.millis || (row && shanghaiEpoch(row.startTime) <= time.millis)) {
      throw new ApiError(-2, '按服务端时间，尚未开课且新的开课时间在未来时才可保存。')
    }
    if (!row || coachId !== row.coachId || startTime !== row.startTime || endTime !== row.endTime) {
      const overlap = await schedulesApi.coachConflict(token, fields, row?.id, lifecycle.signal)
      if (overlap) throw new ApiError(-2, '与教练现有排课冲突。场次 ' + overlap.id + '，开课 ' + overlap.startTime + '。')
    }
    if (lifecycle.signal.aborted) return

    if (!row) {
      sent = true
      const created = await schedulesApi.create(token, draft)
      await finish('已创建场次 ' + created.id + '，状态为「' + scheduleLabels[created.status] + '」。')
      return
    }
    const patch: ScheduleEdit = { id: row.id, version: row.version }
    if (coachId !== row.coachId) patch.coachId = coachId
    if (startTime !== row.startTime) patch.startTime = startTime
    if (endTime !== row.endTime) patch.endTime = endTime
    if (saleTime !== row.saleTime) patch.saleTime = saleTime
    if (capacity !== row.capacity) patch.capacity = capacity
    if (price !== row.price) patch.price = price
    if (Object.keys(patch).length === 2) {
      await finish('场次资料未改动。')
      return
    }
    sent = true
    const updated = await schedulesApi.edit(token, patch)
    let message = '场次已更新，当前剩余名额 ' + updated.remain + '。'
    if (updated.rescheduled) {
      message += ' 开课从 ' + (updated.oldStartTime ?? '—') + ' 调整到 ' + (updated.newStartTime ?? '—')
        + '。受影响待支付单 ' + (updated.affectedPendingBookings ?? '未返回') + '，收紧截止 ' + (updated.tightenedBookings ?? '未返回') + '。'
    }
    await finish(message)
  } catch (error) {
    await handleWriteError(error, sent)
  } finally {
    saving.value = false
  }
}

async function changeStatus(reason: string) {
  const token = session.token
  const current = transition.value
  if (!token || !current || saving.value) return
  saving.value = true
  actionError.value = ''
  let sent = false
  try {
    const { row, status } = current
    if (status === 1) {
      const now = await readServerTime(lifecycle.signal)
      if (row.status !== 4 || shanghaiEpoch(row.startTime) <= now.millis) {
        await finish('只能恢复已取消且尚未开课的场次。', true)
        return
      }
    }
    if (lifecycle.signal.aborted) return
    sent = true
    const result = await schedulesApi.status(token, { id: row.id, version: row.version, status, ...(reason ? { reason } : {}) })
    await finish(result.status === 4
      ? '场次已取消。受影响预约 ' + result.affectedBookings + ' 笔、候补 ' + result.affectedWaitlists + ' 条，退款金额 ¥' + result.refundAmount.toFixed(2) + '。'
      : '场次已恢复可约。此前取消的预约和候补需重新发起。')
  } catch (error) {
    await handleWriteError(error, sent)
  } finally {
    saving.value = false
  }
}

function retryClock() { void syncClock().catch(() => {}) }

onMounted(() => {
  void load()
  void loadOptions()
  retryClock()
  let ticks = 0
  timer = setInterval(() => {
    updateClock()
    if (++ticks % 60 === 0) retryClock()
  }, 1000)
})
onUnmounted(() => {
  lifecycle.abort()
  listRequest?.abort()
  clearInterval(timer)
})
</script>

<template>
  <main class="schedules">
    <div class="schedule-heading">
      <h1><span class="slash" aria-hidden="true"></span>场次管理</h1>
      <ElButton class="action action--primary" :disabled="!options" @click="openEditor()">新建排课</ElButton>
    </div>
    <form class="schedule-filters" @submit.prevent="search">
      <label v-for="filter in optionFilters" :key="filter.key">
        {{ filter.label }}
        <select :aria-label="filter.label" v-model="filters[filter.key]">
          <option value="">全部{{ filter.label }}</option>
          <option v-for="item in filter.values" :key="item.id" :value="item.id">{{ item.name }}</option>
        </select>
      </label>
      <label>开课日期（北京时间）<input v-model="filters.date" type="date" /></label>
      <label>状态
        <select aria-label="状态" v-model="filters.status"><option value="">全部状态</option>
          <option v-for="(label, index) in scheduleLabels" :key="label" :value="String(index)">{{ label }}</option>
        </select>
      </label>
      <div class="schedule-filter-actions">
        <ElButton class="action action--primary" native-type="submit">查询</ElButton>
        <ElButton class="action" @click="clear">清除</ElButton>
      </div>
    </form>

    <p v-if="optionsLoading" role="status">正在加载场馆、课程和教练选项…</p>
    <div v-if="optionsError" class="notice retry" role="alert">选项加载失败。{{ optionsError }}<ElButton class="action" @click="loadOptions">重试选项</ElButton></div>
    <div v-if="clockError" class="notice retry" role="alert">服务端时钟校验失败。{{ clockError }}<ElButton class="action" @click="retryClock">重试校时</ElButton></div>
    <p v-if="feedback" :class="feedback.error ? 'notice' : 'schedule-success'" :role="feedback.error ? 'alert' : 'status'">{{ feedback.text }}</p>

    <section class="schedule-results" aria-label="场次列表" :aria-busy="listLoading">
      <PanelState :loading="listLoading" :error="listError" :empty="results?.records.length === 0 ? '暂无符合条件的场次。' : ''" @retry="load">
        <div v-if="results?.records.length" class="schedule-table-scroll" tabindex="0" aria-label="场次表格">
          <table>
            <thead><tr>
              <th scope="col">场次 ID</th><th scope="col">课程与教练</th><th scope="col">场馆与开课</th>
              <th scope="col">容量</th><th scope="col">单价</th><th scope="col">状态</th><th scope="col">操作</th>
            </tr></thead>
            <tbody>
              <tr v-for="row in results.records" :key="row.id">
                <td class="schedule-id">{{ row.id }}</td>
                <th scope="row">{{ row.courseName }}<small>{{ row.coachName }}</small></th>
                <td>{{ row.venueName }}<small>{{ row.startTime }}</small></td>
                <td>{{ row.bookedCount }} / {{ row.capacity }}</td>
                <td>¥{{ row.price.toFixed(2) }}</td>
                <td><StatusBadge :tone="tones[row.status] ?? 'neutral'">{{ scheduleLabels[row.status] ?? '未知' }}</StatusBadge></td>
                <td class="schedule-actions">
                  <ElButton v-if="row.status < 3 && future(row)" class="action" :disabled="!options" @click="openEditor(row)">编辑</ElButton>
                  <ElButton v-if="row.status < 3" class="action" @click="openTransition(row, 4)">整场取消</ElButton>
                  <ElButton v-if="row.status === 4 && future(row)" class="action" @click="openTransition(row, 1)">恢复可约</ElButton>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </PanelState>
      <nav v-if="results && results.total > 0 && !listLoading" class="schedule-pagination" aria-label="场次分页">
        <span>共 {{ results.total }} 场 · 第 {{ page }} / {{ results.pages }} 页</span>
        <div><ElButton class="action" :disabled="page <= 1" @click="turnPage(page - 1)">上一页</ElButton>
          <ElButton class="action" :disabled="page >= results.pages" @click="turnPage(page + 1)">下一页</ElButton></div>
      </nav>
    </section>
    <ScheduleEditor v-if="editor && options" :row="editor.row" :options="options" :saving="saving" :error="actionError" @close="close" @submit="save" />
    <ScheduleStatusDialog v-if="transition" :row="transition.row" :status="transition.status" :saving="saving" :error="actionError" @close="close" @submit="changeStatus" />
  </main>
</template>

<style scoped>
.schedules { display: grid; gap: 16px; padding: 19px 20px 28px; font-size: 13px; }
.schedule-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
h1 { display: flex; align-items: center; gap: 8px; font-size: 24px; font-weight: 900; min-height: 36px; }
h1 .slash { width: 12px; height: 24px; }
.schedule-filters, .schedule-results { min-width: 0; border: 1px solid var(--line); border-radius: 8px; background: var(--surface); }
.schedule-filters { display: grid; grid-template-columns: 1fr 1.35fr 1fr 1.1fr .85fr auto; gap: 10px; padding: 12px 16px; align-items: end; }
.schedule-filter-actions, .schedule-pagination div, .retry { display: flex; gap: 8px; align-items: center; }
.schedule-filter-actions :deep(.el-button), .schedule-pagination :deep(.el-button), .schedule-actions :deep(.el-button) { margin: 0; }
.schedule-table-scroll { overflow: auto; border-radius: 8px 8px 0 0; }
table { width: 100%; min-width: 810px; border-collapse: collapse; table-layout: fixed; }
th, td { padding: 12px; text-align: left; border-bottom: 1px solid var(--line); overflow-wrap: anywhere; }
thead { color: var(--muted); background: var(--paper); }
thead th { padding-block: 13px; }
th:nth-child(1) { width: 16%; }
th:nth-child(2) { width: 17%; }
th:nth-child(3) { width: 19%; }
th:nth-child(4), th:nth-child(5) { width: 8%; }
th:nth-child(6) { width: 10%; }
small { display: block; color: var(--muted); font-weight: 400; }
.schedule-id { font-variant-numeric: tabular-nums; font-size: 12px; }
.schedule-actions :deep(.el-button) { margin-right: 6px; margin-block: 1px; }
.schedule-pagination { display: flex; gap: 8px; justify-content: space-between; align-items: center; flex-wrap: wrap; padding: 10px 14px; color: var(--muted); }
.schedule-results :deep(.panel-status) { padding: 16px; }
.schedule-success { padding: 10px 14px; border-radius: 6px; color: #1a5c34; background: #eaf4ea; }
@media (max-width: 1040px) { .schedule-filters { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 700px) { .schedules { padding: 14px; } }
@media (max-width: 500px) { .schedule-filters { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
</style>
