<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElButton, ElDialog } from 'element-plus'
import { resourcesApi, type ActiveStatus, type Resource, type ResourcePayload, type ResourceRow } from '../api/resources'
import type { Page } from '../api/courses'
import { errorMessage } from '../api/client'
import { useSessionStore } from '../stores/session'
import ResourceEditor from '../components/ResourceEditor.vue'
import PanelState from '../components/PanelState.vue'
import StatusBadge from '../components/StatusBadge.vue'
import { resourceLabels } from '../resource-fields'

const props = defineProps<{ resource: Resource }>()
const isVenue = props.resource === 'venue'
const label = resourceLabels[props.resource]
const api = resourcesApi(props.resource)
const session = useSessionStore()
const initial = { keyword: '', city: '', status: '' }
const filters = reactive({ ...initial })
const result = ref<Page<ResourceRow>>()
const loading = ref(false)
const listError = ref('')
const writeError = ref('')
const notice = ref('')
const page = ref(1)
const editor = ref<{ row?: ResourceRow }>()
const confirmation = ref<{ row: ResourceRow; status: ActiveStatus }>()
const reason = ref('')
const busy = ref(false)
const initialPassword = ref('')
let applied: ResourcePayload = {}
let controller: AbortController | undefined
let active = true

function displayName(row: ResourceRow) {
  return isVenue ? row.name : row.realName
}

async function load(target: number) {
  if (!session.token || !active) return
  controller?.abort()
  controller = new AbortController()
  const { signal } = controller
  loading.value = true
  listError.value = ''
  result.value = undefined
  page.value = target
  try {
    const data = await api.page(session.token, { ...applied, page: target, pageSize: 10 }, signal)
    if (signal.aborted) return
    if (target > 1 && target > data.pages) {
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
  applied = Object.fromEntries(Object.entries(filters).filter(([, value]) => value !== ''))
  void load(1)
}

function clear() {
  Object.assign(filters, initial)
  search()
}

function openEditor(row?: ResourceRow) {
  writeError.value = ''
  editor.value = { row }
}

function openStatus(row: ResourceRow) {
  writeError.value = ''
  reason.value = ''
  confirmation.value = { row, status: row.status ? 0 : 1 }
}

async function save(values: ResourcePayload) {
  if (!session.token || !editor.value || busy.value) return
  busy.value = true
  writeError.value = ''
  notice.value = ''
  const row = editor.value.row
  try {
    if (row) await api.update(session.token, row.id, values)
    else {
      const saved = await api.create(session.token, values)
      if (active && saved.initialPassword) initialPassword.value = saved.initialPassword
    }
    editor.value = undefined
    notice.value = label.title + (row ? '信息已更新。' : '已新建。')
    await load(row ? page.value : 1)
  } catch (error) {
    writeError.value = errorMessage(error)
  } finally {
    busy.value = false
  }
}

async function changeStatus() {
  if (!session.token || !confirmation.value || busy.value) return
  busy.value = true
  writeError.value = ''
  notice.value = ''
  const { row, status } = confirmation.value
  try {
    const updated = await api.status(session.token, row.id, status, reason.value.trim())
    notice.value = displayName(row) + '已设为' + (updated.status ? label.active : label.inactive)
      + '。受影响场次 ' + updated.affectedSchedules + ' 场。'
    confirmation.value = undefined
    await load(page.value)
  } catch (error) {
    writeError.value = errorMessage(error)
  } finally {
    busy.value = false
  }
}

onMounted(search)
onUnmounted(() => {
  active = false
  initialPassword.value = ''
  controller?.abort()
})
</script>

<template>
  <main>
    <header>
      <h1><span class="slash" aria-hidden="true"></span>{{ label.title }}管理</h1>
      <ElButton class="action action--primary" @click="openEditor()">新建{{ label.title }}</ElButton>
    </header>
    <form class="schedule-filters" autocomplete="off" @submit.prevent="search">
      <label>关键词<input v-model.trim="filters.keyword" type="search" maxlength="50"
        :placeholder="isVenue ? '场馆名称或地址' : '教练姓名或手机号'" /></label>
      <label v-if="isVenue">城市<input v-model.trim="filters.city" maxlength="20" placeholder="全部城市" /></label>
      <div class="states" role="group" aria-label="状态筛选">
        <strong>状态</strong>
        <button type="button" v-for="option in [{ value: '', text: '全部' }, { value: '1', text: label.active }, { value: '0', text: label.inactive }]"
          :key="option.value" :aria-pressed="filters.status === option.value" @click="filters.status = option.value">{{ option.text }}</button>
      </div>
      <div class="filter-actions">
        <ElButton class="action action--primary" native-type="submit">查询</ElButton>
        <ElButton class="action" @click="clear">清除</ElButton>
      </div>
    </form>
    <p v-if="notice" class="feedback" role="status">{{ notice }}</p>
    <section :aria-label="label.title + '列表'" :aria-busy="loading">
      <PanelState :loading="loading" :error="listError"
        :empty="result?.records.length === 0 ? '暂无符合条件的' + label.title + '。' : ''" @retry="load(page)">
        <div v-if="result" class="scroll" tabindex="0" :aria-label="label.title + '数据表格'">
          <table>
            <thead><tr>
              <th scope="col">{{ label.title }} ID</th><th scope="col">{{ isVenue ? '场馆名称' : '姓名' }}</th>
              <template v-if="isVenue"><th scope="col">城市</th><th scope="col">场馆地址</th></template>
              <template v-else><th scope="col">手机号（脱敏）</th><th scope="col">擅长项目</th><th scope="col">评分</th><th scope="col">排课数</th></template>
              <th scope="col">{{ isVenue ? '营业状态' : '在岗状态' }}</th><th scope="col">操作</th>
            </tr></thead>
            <tbody>
              <tr v-for="row in result.records" :key="row.id">
                <td>{{ row.id }}</td><td><strong>{{ displayName(row) }}</strong></td>
                <template v-if="isVenue"><td>{{ row.city }}</td><td>{{ row.address }}</td></template>
                <template v-else><td>{{ row.phone?.includes('*') ? row.phone : '—' }}</td><td>{{ row.specialties || '—' }}</td>
                  <td>{{ row.rating ?? '—' }}</td><td>{{ row.scheduleCount ?? '—' }}</td></template>
                <td><StatusBadge :tone="row.status ? 'good' : 'neutral'">{{ row.status ? label.active : label.inactive }}</StatusBadge></td>
                <td class="row-actions">
                  <ElButton class="action" @click="openEditor(row)">编辑</ElButton>
                  <ElButton class="action" @click="openStatus(row)">设为{{ row.status ? label.inactive : label.active }}</ElButton>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </PanelState>
      <nav v-if="result?.total" :aria-label="label.title + '分页'">
        <span>共 {{ result.total }} 条 · 第 {{ page }} / {{ result.pages }} 页</span>
        <div><ElButton class="action" :disabled="page <= 1" @click="load(page - 1)">上一页</ElButton>
          <ElButton class="action" :disabled="page >= result.pages" @click="load(page + 1)">下一页</ElButton></div>
      </nav>
    </section>
    <p v-if="!isVenue" class="privacy">教练手机号按后端脱敏结果展示。</p>
    <ResourceEditor v-if="editor" :resource="resource" :row="editor.row" :busy="busy" :error="writeError"
      @save="save" @close="editor = undefined" />
    <ElDialog v-if="confirmation" :model-value="true" :title="'确认设为' + (confirmation.status ? label.active : label.inactive)"
      width="min(490px, calc(100vw - 24px))" :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy"
      @update:model-value="confirmation = undefined">
      <form id="resource-status" class="edit-fields" @submit.prevent="changeStatus">
        <p class="wide"><strong>{{ displayName(confirmation.row) }}</strong> · ID {{ confirmation.row.id }}</p>
        <p v-if="confirmation.status === 0" class="wide">未开售和可约场次将取消。已有预约请在预约查询中核对并按需处理退款。</p>
        <p v-else class="wide">可用于新排课。已取消的场次会保留原状态。</p>
        <label class="wide">变更原因（选填）<input v-model="reason" maxlength="100" :disabled="busy" /></label>
        <p v-if="writeError" class="wide notice" role="alert">{{ writeError }}</p>
      </form>
      <template #footer>
        <ElButton class="action" :disabled="busy" @click="confirmation = undefined">取消</ElButton>
        <ElButton class="action action--primary" native-type="submit" form="resource-status" :loading="busy">确认变更</ElButton>
      </template>
    </ElDialog>
    <ElDialog v-if="initialPassword" :model-value="true" title="新账号初始密码" width="min(420px, calc(100vw - 24px))"
      :close-on-click-modal="false" @update:model-value="initialPassword = ''">
      <p>初始密码仅在本次创建时显示。</p><p><strong>{{ initialPassword }}</strong></p>
      <template #footer><ElButton class="action action--primary" @click="initialPassword = ''">完成</ElButton></template>
    </ElDialog>
  </main>
</template>

<style scoped>
main { display: grid; grid-template-columns: minmax(0, 1fr); gap: 16px; padding: 20px; font-size: 13px; }
header, h1, .states, .filter-actions, nav, .row-actions { display: flex; align-items: center; gap: 8px; }
header, nav { justify-content: space-between; flex-wrap: wrap; }
h1 { font-size: 24px; font-weight: 900; }
form.schedule-filters, section, .privacy { border: 1px solid var(--line); background: var(--surface); border-radius: 8px; }
form.schedule-filters { display: flex; gap: 14px; align-items: end; flex-wrap: wrap; padding: 12px 16px; }
form.schedule-filters label:first-child { width: min(260px, 100%); }
form.schedule-filters label:not(:first-child) { width: 115px; }
.states { flex-wrap: wrap; }
.states button { background: var(--surface); color: var(--ink); border: 1px solid var(--line); border-radius: 20px; min-height: 34px; padding: 4px 12px; cursor: pointer; }
.states button[aria-pressed=true] { background: var(--accent); border-color: var(--accent); font-weight: 700; }
.filter-actions { margin-left: auto; }
nav, .privacy, .feedback, section :deep(.panel-status) { padding: 12px 16px; }
.feedback { color: #11643e; background: #e3f1e7; border-radius: 8px; }
.privacy { color: var(--muted); }
.scroll { overflow: auto; border-radius: 8px; }
table { width: 100%; min-width: 790px; border-collapse: collapse; table-layout: auto; }
th, td { padding: 12px; border-bottom: 1px solid var(--line); text-align: left; overflow-wrap: anywhere; }
th { background: var(--paper); color: var(--muted); white-space: nowrap; }
td:first-child { font-variant-numeric: tabular-nums; max-width: 115px; }
td:nth-child(2), td:nth-child(4) { max-width: 210px; }
.row-actions { display: table-cell; white-space: nowrap; }
.row-actions :deep(.el-button + .el-button), .filter-actions :deep(.el-button + .el-button) { margin-left: 4px; }
@media (max-width: 600px) {
  main { padding: 12px; }
  form.schedule-filters label:first-child { width: 100%; }
}
</style>
