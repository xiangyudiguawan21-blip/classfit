<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElButton, ElDialog } from 'element-plus'
import { membersApi, type MemberQuery, type MemberRow, type MemberStatus } from '../api/governance'
import { ApiError, errorMessage } from '../api/client'
import type { Page } from '../api/courses'
import { readServerTime, scheduledTime, shanghaiEpoch } from '../schedule-time'
import { useSessionStore } from '../stores/session'
import PanelState from '../components/PanelState.vue'
import StatusBadge from '../components/StatusBadge.vue'
import '../governance.css'

type Action = 'enable' | 'disable' | 'freeze' | 'unfreeze'

const actionLabel: Record<Action, string> = { enable: '启用账号', disable: '禁用账号', freeze: '设置冻结截止', unfreeze: '解除冻结' }
const roles = ['会员', '教练', '管理员']
const session = useSessionStore()
const filters = reactive({ keyword: '', role: '', status: '' })
const page = ref(1)
const pageSize = 10
let applied: Omit<MemberQuery, 'page' | 'pageSize'> = {}
const result = ref<Page<MemberRow>>()
const loading = ref(true)
const listError = ref('')
const feedback = ref('')
const operationError = ref('')
const target = ref<MemberRow>()
const action = ref<Action>('disable')
const freezeInput = ref('')
const reason = ref('')
const confirmation = ref<MemberStatus>()
const busy = ref(false)
const serverNow = ref<number>()
let clock: Awaited<ReturnType<typeof readServerTime>> | undefined
let timer: number | undefined
let controller: AbortController | undefined
const clockController = new AbortController()

function updateClock() {
  if (clock) serverNow.value = clock.millis + performance.now() - clock.sampledAt
}

async function syncClock() {
  clock = await readServerTime(clockController.signal)
  updateClock()
}

function freezeLabel(row: MemberRow) {
  if (!row.freezeUntil) return '—'
  const time = scheduledTime(row.freezeUntil)
  const deadline = shanghaiEpoch(time)
  return serverNow.value !== undefined && deadline <= serverNow.value ? time + '（已到期）' : time
}

async function load(nextPage: number) {
  const token = session.token
  if (!token || clockController.signal.aborted) return
  controller?.abort()
  controller = new AbortController()
  const { signal } = controller
  loading.value = true
  result.value = undefined
  listError.value = ''
  page.value = nextPage
  try {
    const data = await membersApi.page(token, { ...applied, page: nextPage, pageSize }, signal)
    if (signal.aborted) return
    if (nextPage > Math.max(1, data.pages)) {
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
  const { keyword, role, status } = filters
  applied = {
    ...(keyword.trim() && { keyword: keyword.trim() }),
    ...(role !== '' && { role: Number(role) }),
    ...(status !== '' && { status: Number(status) }),
  }
  void load(1)
}

function clear() {
  Object.assign(filters, { keyword: '', role: '', status: '' })
  search()
}

const availableActions = computed<Action[]>(() => {
  const row = target.value
  if (!row || row.role === 2) return []
  if (row.status === 0) return row.freezeUntil ? ['enable', 'unfreeze'] : ['enable']
  return row.freezeUntil ? ['disable', 'freeze', 'unfreeze'] : ['disable', 'freeze']
})

function open(row: MemberRow) {
  if (row.role === 2) return
  target.value = row
  action.value = row.status ? 'disable' : 'enable'
  freezeInput.value = row.freezeUntil?.replace(' ', 'T') ?? ''
  reason.value = ''
  operationError.value = ''
  confirmation.value = undefined
}

function review() {
  const row = target.value
  if (!row || !availableActions.value.includes(action.value)) return
  operationError.value = ''
  const trimmed = reason.value.trim()
  if (!trimmed || trimmed.length > 200) {
    operationError.value = '请填写操作原因，最多 200 个字符。'
    return
  }
  const data: MemberStatus = { id: row.id, reason: trimmed, status: row.status }
  if (action.value === 'enable') data.status = 1
  if (action.value === 'disable') data.status = 0
  if (action.value === 'unfreeze') data.freezeUntil = null
  if (action.value === 'freeze') {
    const deadline = scheduledTime(freezeInput.value)
    if (!Number.isFinite(shanghaiEpoch(deadline))) {
      operationError.value = '请选择有效的北京时间。'
      return
    }
    data.freezeUntil = deadline
  }
  confirmation.value = data
}

async function save() {
  const data = confirmation.value
  const token = session.token
  if (!token || !data || !target.value || busy.value) return
  busy.value = true
  operationError.value = ''
  feedback.value = ''
  let submitted = false
  try {
    if (typeof data.freezeUntil === 'string') {
      await syncClock()
      if (shanghaiEpoch(data.freezeUntil) <= (serverNow.value ?? Infinity)) {
        confirmation.value = undefined
        operationError.value = '冻结截止必须晚于当前服务端时间。'
        return
      }
    }
    if (clockController.signal.aborted) return
    submitted = true
    const saved = await membersApi.status(token, data)
    feedback.value = '已更新账号。当前状态为' + (saved.status ? '正常' : '已禁用') +
      (saved.freezeUntil ? '，冻结截止 ' + scheduledTime(saved.freezeUntil) + '（北京时间）。' : '，无冻结截止时间。')
    target.value = undefined
    await load(page.value)
  } catch (error) {
    if (submitted && !(error instanceof ApiError)) {
      target.value = undefined
      await load(page.value)
      feedback.value = '暂未确认变更结果，请核对重新读取的账号状态。'
    } else {
      confirmation.value = undefined
      operationError.value = errorMessage(error)
    }
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  search()
  void syncClock().catch(() => {})
  timer = window.setInterval(updateClock, 1000)
})
onUnmounted(() => {
  clearInterval(timer)
  clockController.abort()
  controller?.abort()
})
</script>

<template>
  <main class="governance">
    <header class="governance-header"><h1><span class="slash" aria-hidden="true"></span>会员治理</h1></header>
    <form class="schedule-filters governance-filters" autocomplete="off" @submit.prevent="search">
      <label class="keyword">关键词<input v-model="filters.keyword" type="search" placeholder="昵称或手机号" /></label>
      <label>角色<select v-model="filters.role">
        <option value="">会员和教练</option>
        <option v-for="(label, index) in roles" :key="label" :value="String(index)">{{ label }}</option>
      </select></label>
      <div class="status-filter" role="group" aria-label="账号状态">
        <strong>账号状态</strong>
        <button v-for="option in [{ value: '', label: '全部' }, { value: '1', label: '正常' }, { value: '0', label: '已禁用' }]"
          :key="option.value" type="button" :aria-pressed="filters.status === option.value" @click="filters.status = option.value">{{ option.label }}</button>
      </div>
      <div class="governance-actions filter-actions">
        <ElButton class="action action--primary" native-type="submit">查询</ElButton>
        <ElButton class="action" @click="clear">清除</ElButton>
      </div>
    </form>
    <p v-if="feedback" class="governance-success" role="status">{{ feedback }}</p>
    <section class="governance-panel" aria-label="账号列表" :aria-busy="loading">
      <PanelState :loading="loading" :error="listError" :empty="result?.records.length === 0 ? '暂无符合条件的账号。' : ''" @retry="load(page)">
        <div v-if="result" class="governance-scroll" tabindex="0" aria-label="账号数据表格">
          <table>
            <thead><tr>
              <th scope="col">账号 ID</th><th scope="col">昵称与角色</th><th scope="col">手机号</th>
              <th scope="col">信用与爽约</th><th scope="col">账号状态</th><th scope="col">冻结截止（北京时间）</th><th scope="col">操作</th>
            </tr></thead>
            <tbody>
              <tr v-for="row in result.records" :key="row.id">
                <td class="member-id">{{ row.id }}</td>
                <td class="nickname"><strong>{{ row.nickname || '—' }}</strong><small>{{ roles[row.role] ?? '—' }}</small></td>
                <td>{{ row.phone || '—' }}</td>
                <td>信用 {{ row.creditScore ?? '—' }}<small>爽约 {{ row.noShowCount ?? '—' }} 次</small></td>
                <td><StatusBadge :tone="row.status ? 'good' : 'bad'">{{ row.status ? '正常' : '已禁用' }}</StatusBadge></td>
                <td>{{ freezeLabel(row) }}</td>
                <td><ElButton v-if="row.role !== 2" class="action" @click="open(row)">变更状态</ElButton><span v-else>管理员只读</span></td>
              </tr>
            </tbody>
          </table>
        </div>
      </PanelState>
      <nav v-if="result?.total" class="governance-pagination" aria-label="会员治理分页">
        <span>共 {{ result.total }} 条 · 第 {{ page }} / {{ result.pages }} 页</span>
        <div class="governance-actions">
          <ElButton class="action" :disabled="page <= 1" @click="load(page - 1)">上一页</ElButton>
          <ElButton class="action" :disabled="page >= result.pages" @click="load(page + 1)">下一页</ElButton>
        </div>
      </nav>
    </section>
    <ElDialog v-if="target" :model-value="true" class="governance-dialog" :title="confirmation ? '确认' + actionLabel[action] : '变更账号状态'"
      width="min(490px, calc(100vw - 24px))" :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy"
      @update:model-value="target = undefined">
      <form id="member-status" class="edit-fields" autocomplete="off" novalidate @submit.prevent="confirmation ? save() : review()">
        <p class="wide"><strong>{{ target.nickname || '—' }}</strong> · {{ roles[target.role] }} · ID {{ target.id }}</p>
        <p class="wide editor-note">当前{{ target.status ? '正常' : '已禁用' }} · 冻结截止 {{ freezeLabel(target) }}</p>
        <template v-if="confirmation">
          <p class="wide">拟执行 {{ actionLabel[action] }}<template v-if="confirmation.freezeUntil">至 {{ confirmation.freezeUntil }}（北京时间）</template>。</p>
          <p class="wide">操作原因 · {{ confirmation.reason }}</p>
        </template>
        <template v-else>
          <label class="wide">操作<select v-model="action" aria-label="操作">
            <option v-for="option in availableActions" :key="option" :value="option">{{ actionLabel[option] }}</option>
          </select></label>
          <label v-if="action === 'freeze'" class="wide">冻结截止（北京时间）
            <input v-model="freezeInput" type="datetime-local" step="1" required />
          </label>
          <label class="wide">操作原因（必填）<textarea v-model="reason" maxlength="200" required /></label>
        </template>
        <p v-if="action === 'disable'" class="wide editor-note">禁用会撤销该账号的现有小程序会话。</p>
        <p v-if="action === 'freeze'" class="wide editor-note">冻结期内限制约课和领券，账号保持正常。</p>
        <p v-if="action === 'enable' && target.freezeUntil" class="wide editor-note">启用后保留现有冻结截止时间。</p>
        <p v-if="operationError" class="wide notice" role="alert">{{ operationError }}</p>
      </form>
      <template #footer>
        <ElButton class="action" :disabled="busy" @click="confirmation ? confirmation = undefined : target = undefined">{{ confirmation ? '返回编辑' : '取消' }}</ElButton>
        <ElButton class="action action--primary" native-type="submit" form="member-status" :loading="busy">{{ confirmation ? '确认变更' : '核对变更' }}</ElButton>
      </template>
    </ElDialog>
  </main>
</template>

<style scoped>
.governance-filters, .status-filter { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.governance-filters label { display: flex; align-items: center; white-space: nowrap; }
.keyword input { width: min(195px, 50vw); }
.status-filter button { background: var(--surface); border: 1px solid var(--line); border-radius: 20px; min-height: 34px; padding: 4px 12px; cursor: pointer; }
.status-filter button[aria-pressed=true] { background: var(--accent); border-color: var(--accent); font-weight: 700; }
.filter-actions { margin-left: auto; }
.member-id { width: 180px; font-variant-numeric: tabular-nums; }
.nickname { max-width: 215px; }
small { display: block; color: var(--muted); }
</style>
