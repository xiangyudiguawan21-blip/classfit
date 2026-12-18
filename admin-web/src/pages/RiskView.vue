<script setup lang="ts">
import { ref } from 'vue'
import { riskPage } from '../api/knowledge'
import { scheduledTime, shanghaiEpoch } from '../schedule-time'
import { useOperationsPage } from '../use-operations-page'
import OperationsList from '../components/OperationsList.vue'
import StatusBadge from '../components/StatusBadge.vue'

const actions = { booking: '预约', coupon: '领券', 'group-buy': '拼团', login: '登录' } as const
const levels = ['观察', '限流', '拉黑']
const tones = ['neutral', 'pending', 'bad'] as const
const timeError = ref('')
const { filters, page, result, loading, listError, load, search, clear } = useOperationsPage(
  (token, params, signal) => {
    const startTime = typeof params.startTime === 'string' ? scheduledTime(params.startTime) : undefined
    const endTime = typeof params.endTime === 'string' ? scheduledTime(params.endTime) : undefined
    return riskPage(token, { ...params, ...(startTime ? { startTime } : {}), ...(endTime ? { endTime } : {}) }, signal)
  }, { userId: '', ip: '', deviceId: '', action: '', level: '', startTime: '', endTime: '' },
)

function apply() {
  timeError.value = ''
  const start = shanghaiEpoch(scheduledTime(filters.startTime))
  const end = shanghaiEpoch(scheduledTime(filters.endTime))
  if ((filters.startTime && !Number.isFinite(start)) || (filters.endTime && !Number.isFinite(end)) ||
      (Number.isFinite(start) && Number.isFinite(end) && (end < start || end - start > 30 * 86400000))) {
    timeError.value = '请核对北京时间起止，结束时间须不早于起始时间，范围最多 30 天。'
    return
  }
  if (filters.userId.trim() && !/^\d{1,20}$/.test(filters.userId.trim())) {
    timeError.value = '用户 ID 须为数字字符串。'
    return
  }
  search()
}

function reset() {
  timeError.value = ''
  clear()
}

function suffix(value: string | null, length = 4) {
  if (!value) return '—'
  if (/^••••.{0,4}$/u.test(value)) return value
  return '••••' + (value.length > length ? value.slice(-length) : '')
}

function maskedIp(value: string | null) {
  if (!value) return '—'
  if (/^\d{1,3}\.\d{1,3}\.\*\.\*$/.test(value)) return value
  const groups = value.split('.')
  if (groups.length === 4 && groups.every((group) => /^\d{1,3}$/.test(group))) return groups.slice(0, 2).join('.') + '.*.*'
  return '••••'
}
</script>

<template>
  <OperationsList title="风险记录" :loading="loading" :error="listError" :empty="result?.records.length === 0"
    :page="page" :pages="result?.pages" :total="result?.total" @search="apply" @clear="reset" @load="load">
    <template #filters>
      <label>用户 ID<input v-model="filters.userId" inputmode="numeric" maxlength="20" /></label>
      <label>IP 前缀<input v-model="filters.ip" maxlength="45" /></label>
      <label>设备指纹<input v-model="filters.deviceId" maxlength="64" /></label>
      <label>触发动作<select v-model="filters.action"><option value="">全部</option>
        <option v-for="(label, key) in actions" :key="key" :value="key">{{ label }}</option>
      </select></label>
      <label>风险等级<select v-model="filters.level"><option value="">全部</option>
        <option v-for="(label, index) in levels" :key="label" :value="String(index + 1)">{{ label }}</option>
      </select></label>
      <label class="operation-keyword">起始时间（北京时间）<input v-model="filters.startTime" type="datetime-local" step="1" /></label>
      <label class="operation-keyword">截止时间（北京时间）<input v-model="filters.endTime" type="datetime-local" step="1" /></label>
    </template>
    <template #feedback><p v-if="timeError" class="notice" role="alert">{{ timeError }}</p></template>
    <thead><tr><th scope="col">事件 ID</th><th scope="col">命中规则</th><th scope="col">等级</th>
      <th scope="col">对象（脱敏）</th><th scope="col">设备 / IP 摘要</th><th scope="col">触发时间</th><th scope="col">预约冻结</th></tr></thead>
    <tbody><tr v-for="row in result?.records" :key="row.id">
      <td>{{ row.id }}</td>
      <td><strong>{{ row.hitRule }}</strong><small>{{ actions[row.action as keyof typeof actions] || row.action }} · {{ row.requestPath?.split(/[?#]/)[0] || '—' }}</small></td>
      <td><StatusBadge :tone="tones[row.level - 1]">{{ levels[row.level - 1] }}</StatusBadge></td>
      <td>{{ row.nickname ? (row.nickname === '＊' ? '＊' : Array.from(row.nickname)[0] + '＊') : '—' }}<small>{{ suffix(row.userId) }}</small></td>
      <td>{{ suffix(row.deviceId) }}<small>{{ maskedIp(row.ip) }}</small></td>
      <td>{{ row.createTime }}</td>
      <td>{{ row.frozen == null ? '—' : row.frozen ? '冻结中' : '未冻结' }}<small v-if="row.freezeUntil">截止 {{ row.freezeUntil }}</small></td>
    </tr></tbody>
  </OperationsList>
</template>
