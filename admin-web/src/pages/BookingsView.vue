<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElButton } from 'element-plus'
import { useSessionStore } from '../stores/session'
import { bookingsApi, money, refundStates, statuses, tones, type BookingRow } from '../api/bookings'
import type { Page } from '../api/courses'
import { errorMessage } from '../api/client'
import PanelState from '../components/PanelState.vue'
import StatusBadge from '../components/StatusBadge.vue'

const session = useSessionStore()
const initial = { keyword: '', scheduleId: '', status: '', startDate: '', endDate: '' }
const filters = reactive({ ...initial })
const result = ref<Page<BookingRow>>()
const loading = ref(false)
const error = ref('')
const page = ref(1)
let applied: Record<string, string> = {}
let controller: AbortController | undefined

async function load(target: number) {
  if (!session.token) return
  controller?.abort()
  controller = new AbortController()
  const { signal } = controller
  page.value = target
  loading.value = true
  error.value = ''
  result.value = undefined
  try {
    const response = await bookingsApi.page(session.token, { ...applied, page: target, pageSize: 10 }, signal)
    if (!signal.aborted) result.value = response
  } catch (cause) {
    if (!signal.aborted) error.value = errorMessage(cause)
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

function search() {
  applied = Object.fromEntries(Object.entries(filters).filter(([, value]) => value !== ''))
  void load(1)
}

function clear() {
  Object.assign(filters, initial)
  search()
}

onMounted(search)
onUnmounted(() => controller?.abort())
</script>

<template>
  <main>
    <h1><span class="slash"></span>预约查询</h1>
    <form class="schedule-filters" autocomplete="off" @submit.prevent="search">
      <label>关键词<input v-model.trim="filters.keyword" type="search" placeholder="订单号、会员昵称或手机号" /></label>
      <label>场次 ID<input v-model.trim="filters.scheduleId" inputmode="numeric" pattern="[0-9]{1,19}" placeholder="全部场次" /></label>
      <label>开课起日<input v-model="filters.startDate" type="date" :max="filters.endDate" /></label>
      <label>开课止日<input v-model="filters.endDate" type="date" :min="filters.startDate" /></label>
      <div class="actions">
        <ElButton class="action action--primary" native-type="submit">查询</ElButton>
        <ElButton class="action" @click="clear">清除</ElButton>
      </div>
      <div class="states" role="group" aria-label="预约状态">
        <strong>状态</strong>
        <button v-for="(label, i) in ['全部', ...statuses]" :key="label" type="button"
          :aria-pressed="filters.status === (i ? String(i - 1) : '')"
          @click="filters.status = i ? String(i - 1) : ''">{{ label }}</button>
      </div>
    </form>
    <section aria-label="预约列表" :aria-busy="loading">
      <PanelState :loading="loading" :error="error" :empty="result?.records.length === 0 ? '暂无符合条件的预约。' : ''" @retry="load(page)">
        <div v-if="result" class="scroll" tabindex="0">
          <table>
            <thead><tr>
              <th>预约单号</th><th>授课场次</th><th>会员（脱敏）</th><th>订单金额</th><th>预约状态</th><th>退款状态</th><th>操作</th>
            </tr></thead>
            <tbody>
              <tr v-for="row in result.records" :key="row.id">
                <td><span>{{ row.orderNo }}</span><small>{{ row.createTime }}</small></td>
                <td><strong>{{ row.courseName }}</strong><small>{{ row.startTime }}</small>{{ row.venueName }} · {{ row.coachName }}</td>
                <td>{{ row.nickname }}<small>{{ row.phone?.includes('*') ? row.phone : '—' }}</small></td>
                <td><strong>{{ money(row.payAmount) }}</strong></td>
                <td><StatusBadge :tone="tones[row.status]">{{ statuses[row.status] }}</StatusBadge></td>
                <td>{{ row.refundStatus == null ? (row.status >= 5 ? statuses[row.status] : '—') : refundStates[row.refundStatus] }}</td>
                <td><ElButton class="action" @click="$router.push({ name: 'booking-detail', params: { id: row.id } })">详情</ElButton></td>
              </tr>
            </tbody>
          </table>
        </div>
      </PanelState>
      <nav v-if="result?.total" aria-label="预约分页">
        共 {{ result.total }} 笔 · 第 {{ page }} / {{ result.pages }} 页
        <div>
          <ElButton class="action" :disabled="page <= 1" @click="load(page - 1)">上一页</ElButton>
          <ElButton class="action" :disabled="page >= result.pages" @click="load(page + 1)">下一页</ElButton>
        </div>
      </nav>
    </section>
  </main>
</template>

<style scoped>
main { display: grid; grid-template-columns: minmax(0, 1fr); gap: 16px; padding: 20px; font-size: 13px; }
h1 { display: flex; align-items: center; gap: 8px; font-size: 24px; font-weight: 900; }
form, section { border: 1px solid var(--line); border-radius: 8px; background: var(--surface); }
form { display: grid; align-items: end; grid-template-columns: 1.5fr 1.25fr 1fr 1fr auto; gap: 12px; padding: 12px 16px; }
.states, nav { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.states { grid-column: 1 / -1; }
.states button { border: 1px solid var(--line); border-radius: 20px; background: white; padding: 5px 14px; cursor: pointer; }
.states button[aria-pressed=true] { background: var(--accent); border-color: var(--accent); font-weight: bold; }
.scroll { overflow: auto; border-radius: 8px; }
table { width: 100%; min-width: 845px; border-collapse: collapse; font-variant-numeric: tabular-nums; }
th, td { padding: 12px; text-align: left; border-bottom: 1px solid var(--line); white-space: nowrap; }
td:nth-child(2), td:nth-child(3) { max-width: 210px; white-space: normal; overflow-wrap: anywhere; }
th { background: var(--paper); color: var(--muted); }
small { display: block; color: var(--muted); font-size: 12px; }
nav { padding: 12px; justify-content: space-between; }
section :deep(.panel-status) { padding: 16px; }
@media (max-width: 1120px) { form { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 500px) { form { grid-template-columns: 1fr; } main { padding: 12px; } }
</style>
