<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElButton, ElDialog } from 'element-plus'
import { rulesApi, type CancelRule, type RuleListing } from '../api/governance'
import { errorMessage } from '../api/client'
import { useSessionStore } from '../stores/session'
import PanelState from '../components/PanelState.vue'
import StatusBadge from '../components/StatusBadge.vue'
import '../governance.css'

const session = useSessionStore()
const snapshot = ref<RuleListing>()
const draft = ref<CancelRule[]>([])
const loading = ref(true)
const saving = ref(false)
const loadError = ref('')
const draftError = ref('')
const feedback = ref('')
const confirmation = ref(false)
let controller: AbortController | undefined
let active = true

function values(rule: CancelRule) {
  return JSON.stringify([rule.id, rule.name, rule.hoursBefore, rule.feeRatio, rule.deductCredits, rule.enabled, rule.sort])
}

const displayRules = computed(() => [...draft.value].sort((a, b) => a.sort - b.sort || b.hoursBefore - a.hoursBefore))
const payload = computed(() => draft.value.map((rule) => ({ ...rule, name: rule.name.trim() })))
const changes = computed(() => {
  const previous = snapshot.value?.list ?? []
  const byId = new Map(previous.map((rule) => [rule.id, rule]))
  const retained = new Set(payload.value.map((rule) => rule.id))
  return {
    added: payload.value.filter((rule) => !rule.id),
    modified: payload.value.flatMap((rule) => {
      const before = rule.id ? byId.get(rule.id) : undefined
      return before && values(before) !== values(rule) ? [{ before, after: rule }] : []
    }),
    removed: previous.filter((rule) => !retained.has(rule.id)),
  }
})
const dirty = computed(() => Object.values(changes.value).some((entries) => entries.length > 0))

async function load() {
  const token = session.token
  if (!active || !token) return
  controller?.abort()
  controller = new AbortController()
  const { signal } = controller
  loading.value = true
  loadError.value = ''
  snapshot.value = undefined
  try {
    const current = await rulesApi.list(token, signal)
    if (signal.aborted) return
    if (!Array.isArray(current?.list)) throw new Error('Invalid rule list')
    snapshot.value = current
    reset()
  } catch (error) {
    if (!signal.aborted) loadError.value = errorMessage(error)
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

function reset() {
  draft.value = snapshot.value?.list.map((rule) => ({ ...rule })) ?? []
  draftError.value = ''
}

function add() {
  const used = new Set(draft.value.map((rule) => rule.hoursBefore))
  const hoursBefore = Array.from({ length: 169 }, (_, index) => index).find((hour) => !used.has(hour)) ?? 0
  const usedSorts = new Set(draft.value.map((rule) => rule.sort))
  const sort = Array.from({ length: 10 }, (_, index) => index + 1).find((order) => order > Math.max(0, ...usedSorts))
    ?? Array.from({ length: 10 }, (_, index) => index + 1).find((order) => !usedSorts.has(order)) ?? 10
  draft.value.push({ name: '', hoursBefore, feeRatio: 0, sort, deductCredits: false, enabled: true })
}

function review() {
  draftError.value = ''
  if (!snapshot.value || !dirty.value) return
  const rules = payload.value
  const integer = (value: number, min: number, max: number) => Number.isInteger(value) && value >= min && value <= max

  if (rules.length < 1 || rules.length > 10) draftError.value = '请保留 1 至 10 条取消规则。'
  else if (rules.some((rule) => !rule.name || rule.name.length > 50)) draftError.value = '每条规则都需要名称，最多 50 个字符。'
  else if (rules.some((rule) => !integer(rule.hoursBefore, 0, 168))) draftError.value = '距开课小时数必须为 0 至 168 的整数。'
  else if (new Set(rules.map((rule) => rule.hoursBefore)).size !== rules.length) draftError.value = '距开课小时数不能重复。'
  else if (!rules.some((rule) => rule.hoursBefore === 0 && rule.enabled)) draftError.value = '必须保留一条启用的 0 小时兜底规则。'
  else if (rules.some((rule) => rule.feeRatio < 0 || rule.feeRatio > 1
    || rule.feeRatio !== Math.round(rule.feeRatio * 100) / 100)) draftError.value = '扣费百分比须为 0 至 100 的整数。'
  else if (rules.some((rule) => !integer(rule.sort, 1, 10))) draftError.value = '展示顺序必须为 1 至 10 的整数。'
  else confirmation.value = true
}

function describe(rule: CancelRule) {
  return [rule.name, rule.hoursBefore + ' 小时', Math.round(rule.feeRatio * 100) + '%',
    rule.deductCredits ? '扣一次卡' : '不扣次', rule.enabled ? '启用' : '停用', '顺序 ' + rule.sort].join(' · ')
}

async function save() {
  const baseline = snapshot.value
  const token = session.token
  if (!token || !baseline || saving.value || !confirmation.value) return
  saving.value = true
  feedback.value = ''
  draftError.value = ''
  let submitted = false
  try {
    const latest = await rulesApi.list(token, controller?.signal)
    if (!active || token !== session.token) return
    const signature = (listing: RuleListing) => listing.list.map(values).sort().join('\n')
    if (latest.updatedAt !== baseline.updatedAt || signature(latest) !== signature(baseline)) {
      confirmation.value = false
      snapshot.value = latest
      reset()
      draftError.value = '服务端规则已变更，已读取当前版本。请核对后重新编辑。'
      return
    }
    submitted = true
    const saved = await rulesApi.replace(token, payload.value)
    confirmation.value = false
    feedback.value = '已保存 ' + saved.saved + ' 条规则，其中启用 ' + saved.enabledCount + ' 条。'
    await load()
  } catch (error) {
    confirmation.value = false
    const message = errorMessage(error)
    if (submitted) {
      await load()
      draftError.value = message + ' 请核对重新读取的规则后再提交。'
    } else {
      draftError.value = message + ' 请重新确认提交。'
    }
  } finally {
    saving.value = false
  }
}

onMounted(load)
onUnmounted(() => { active = false; controller?.abort() })
</script>

<template>
  <main class="governance">
    <header class="governance-header">
      <h1><span class="slash" aria-hidden="true"></span>取消规则管理</h1>
      <div class="governance-actions">
        <ElButton class="action" :disabled="!snapshot || !dirty || saving" @click="reset">撤销修改</ElButton>
        <ElButton class="action action--primary" :disabled="!snapshot || !dirty || saving" @click="review">保存规则</ElButton>
      </div>
    </header>
    <p class="governance-note">规则变更适用于保存后新建的预约，历史预约沿用创建时的规则快照。扣费按开课小时档匹配，展示顺序仅影响本页。页面以整数百分比填写，30% 提交为接口比例 0.30。</p>
    <p v-if="feedback" class="governance-success" role="status">{{ feedback }}</p>
    <p v-if="draftError" class="notice" role="alert">{{ draftError }}</p>
    <section class="governance-panel" aria-label="取消规则列表" :aria-busy="loading">
      <PanelState :loading="loading" :error="loadError" :empty="snapshot && !draft.length ? '暂无取消规则。请新增启用的 0 小时兜底规则。' : ''" @retry="load">
        <div v-if="snapshot" class="governance-scroll" tabindex="0" aria-label="取消规则数据表格">
          <table>
            <thead><tr>
              <th scope="col">规则名称</th><th scope="col">距开课（小时）</th><th scope="col">扣费（%）</th>
              <th scope="col">扣一次卡</th><th scope="col">启用状态</th><th scope="col">展示顺序</th><th scope="col">操作</th>
            </tr></thead>
            <tbody>
              <tr v-for="(rule, index) in displayRules" :key="rule.id ?? draft.indexOf(rule)">
                <td><input v-model="rule.name" maxlength="50" :aria-label="'规则 ' + (index + 1) + ' 名称'" /></td>
                <td><input v-model.number="rule.hoursBefore" type="number" min="0" max="168" :aria-label="'规则 ' + (index + 1) + ' 距开课小时数'" /></td>
                <td><input type="number" min="0" max="100" :value="typeof rule.feeRatio === 'number' && Number.isFinite(rule.feeRatio) ? Number((rule.feeRatio * 100).toFixed(4)) : ''"
                  :aria-label="'规则 ' + (index + 1) + ' 扣费百分比'" @input="rule.feeRatio = ($event.target as HTMLInputElement).valueAsNumber / 100" /></td>
                <td><label><input v-model="rule.deductCredits" type="checkbox" :aria-label="'规则 ' + (index + 1) + ' 扣一次卡'" />扣次</label></td>
                <td><label><input v-model="rule.enabled" type="checkbox" :aria-label="'规则 ' + (index + 1) + ' 启用'" />{{ rule.enabled ? '启用' : '停用' }}</label></td>
                <td><input v-model.number="rule.sort" type="number" min="1" max="10" :aria-label="'规则 ' + (index + 1) + ' 展示顺序'" /></td>
                <td><ElButton class="action" @click="draft.splice(draft.indexOf(rule), 1)">移除</ElButton></td>
              </tr>
            </tbody>
          </table>
        </div>
      </PanelState>
      <footer v-if="snapshot" class="governance-pagination">
        <span>{{ draft.length }} / 10 条 · 最近更新 {{ snapshot.updatedAt?.replace('T', ' ') ?? '—' }}</span>
        <ElButton class="action" :disabled="draft.length >= 10 || saving" @click="add">新增规则</ElButton>
      </footer>
    </section>
    <ElDialog v-if="confirmation" :model-value="true" title="确认覆盖取消规则" width="min(640px, calc(100vw - 24px))"
      :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @update:model-value="confirmation = false">
      <p>本次将提交完整的 {{ payload.length }} 条规则。请核对以下变更。</p>
      <dl class="rule-changes">
        <dt>新增 {{ changes.added.length }} 条</dt><dd v-for="rule in changes.added" :key="rule.hoursBefore">{{ describe(rule) }}</dd>
        <dt>修改 {{ changes.modified.length }} 条</dt><dd v-for="entry in changes.modified" :key="entry.before.id">
          <div>原值 {{ describe(entry.before) }}</div><div>新值 {{ describe(entry.after) }}</div>
        </dd>
        <dt>移除 {{ changes.removed.length }} 条</dt><dd v-for="rule in changes.removed" :key="rule.id">{{ describe(rule) }}</dd>
      </dl>
      <template #footer>
        <ElButton class="action" :disabled="saving" @click="confirmation = false">返回编辑</ElButton>
        <ElButton class="action action--primary" :loading="saving" @click="save">确认保存</ElButton>
      </template>
    </ElDialog>
  </main>
</template>

<style scoped>
.governance td input:not([type=checkbox]) { width: 100%; min-width: 66px; height: 34px; border: 1px solid var(--line); border-radius: 7px; padding: 0 7px; background: var(--surface); }
.governance td:first-child { width: 33%; }
.governance td label { white-space: nowrap; display: inline-flex; align-items: center; gap: 4px; }
.governance td input[type=checkbox] { accent-color: var(--focus); }
.rule-changes { margin-top: 12px; max-height: 48vh; overflow: auto; overflow-wrap: anywhere; }
.rule-changes dt { font-weight: 700; margin-top: 8px; }
.rule-changes dd { padding: 4px 8px; }
</style>
