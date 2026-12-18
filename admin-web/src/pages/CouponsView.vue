<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElButton } from 'element-plus'
import { couponApi, type ActiveStatus, type CouponDraft, type CouponRow } from '../api/operations'
import { ApiError, errorMessage } from '../api/client'
import { readServerTime, scheduledTime, shanghaiEpoch } from '../schedule-time'
import { integerIn, useOperationsPage } from '../use-operations-page'
import OperationsList from '../components/OperationsList.vue'
import OperationsDialog from '../components/OperationsDialog.vue'
import StatusBadge from '../components/StatusBadge.vue'

const types = ['', '满减', '折扣', '次卡立减']
const statusLabels = ['已停发', '发放中']
const { filters, page, result, loading, listError, feedback, busy, writeError, load, search, clear, write } =
  useOperationsPage(couponApi.page, { keyword: '', status: '', type: '' })
const formDefaults = { name: '', type: 1 as CouponDraft['type'], threshold: 0, amount: '', percent: '', totalNum: 100,
  perUserLimit: 1, validDays: 7, end: '', status: 1 as ActiveStatus }
const form = reactive({ ...formDefaults })
const editor = ref(false)
const target = ref<CouponRow>()
const reason = ref('')
const formError = ref('')
const currency = (value: number | null) => value == null ? '—' : '¥' + value.toFixed(2)

function offer(row: CouponRow) {
  if (row.type === 3) return '次卡立减 ' + currency(row.discountAmount)
  const threshold = row.thresholdAmount ? '满 ' + currency(row.thresholdAmount) : '无门槛'
  const benefit = row.type === 2
    ? (row.discountRatio == null ? '—' : Math.round(row.discountRatio * 100) + '% 原价')
    : '减 ' + currency(row.discountAmount)
  return threshold + ' · ' + benefit
}

function openEditor() {
  Object.assign(form, formDefaults)
  formError.value = writeError.value = ''
  editor.value = true
}

function confirmStatus(row: CouponRow) {
  reason.value = ''
  formError.value = writeError.value = ''
  target.value = row
}

function close() {
  editor.value = false
  target.value = undefined
}

function moneyIn(value: number, min: number) {
  const cents = Math.round(value * 100)
  return cents / 100 === value && integerIn(cents, min * 100, 9999999999)
}

function create() {
  const { name, type, threshold, amount, percent, totalNum, perUserLimit, validDays, end, status } = form
  formError.value = ''
  writeError.value = ''
  const data: CouponDraft = { name: name.trim(), type, totalNum, perUserLimit, validDays, status }
  if (!data.name || data.name.length > 50) formError.value = '请输入券名称，最多 50 个字符。'
  else if (type !== 3 && (String(threshold) === '' || !moneyIn(threshold, 0))) formError.value = '请输入有效门槛金额，支持两位小数。'
  else if (type === 2 && !integerIn(Number(percent), 1, 99)) formError.value = '折扣须为原价的 1% 至 99%，填写整数。'
  else if (type !== 2 && !moneyIn(Number(amount), 0.01)) formError.value = '立减金额须大于 0，支持两位小数。'
  else if (!integerIn(totalNum, 1, 100000)) formError.value = '发行总量须为 1 至 100000 的整数。'
  else if (!integerIn(perUserLimit, 1, 10)) formError.value = '每人限领须为 1 至 10 的整数。'
  else if (!integerIn(validDays, 1, 365)) formError.value = '领取后有效天数须为 1 至 365 的整数。'
  if (formError.value) return

  if (type !== 3) data.thresholdAmount = threshold
  if (type === 2) data.discountRatio = Number(percent) / 100
  else data.discountAmount = Number(amount)
  if (end) data.receiveEndTime = scheduledTime(end)
  void write(async (token) => {
    if (data.receiveEndTime) {
      const deadline = shanghaiEpoch(data.receiveEndTime)
      const { millis } = await readServerTime().catch((error) => { throw new ApiError(1003, errorMessage(error)) })
      if (!Number.isFinite(deadline) || deadline <= millis) {
        throw new ApiError(1003, '领取截止时间必须晚于当前服务端时间。')
      }
    }
    const saved = await couponApi.create(token, data)
    return '已新增优惠券「' + saved.name + '」。'
  }, close, 1)
}

function changeStatus() {
  const row = target.value
  if (!row) return
  const text = reason.value.trim()
  void write(async (token) => {
    const saved = await couponApi.status(token, { id: row.id, status: row.status ? 0 : 1, version: row.version, ...(text ? { reason: text } : {}) })
    return '「' + row.name + '」已设为' + statusLabels[saved.status] + '。'
  }, close)
}
</script>

<template>
  <OperationsList title="优惠券运营" :loading="loading" :error="listError" :empty="result?.records.length === 0"
    :page="page" :pages="result?.pages" :total="result?.total" @search="search" @clear="clear" @load="load">
    <template #header><ElButton class="action action--primary" @click="openEditor">新增优惠券</ElButton></template>
    <template #filters>
      <label class="operation-keyword">关键词<input v-model="filters.keyword" type="search" maxlength="50" placeholder="优惠券名称" /></label>
      <label>券类型<select v-model="filters.type">
        <option value="">全部类型</option><option v-for="id in [1, 2, 3]" :key="id" :value="String(id)">{{ types[id] }}</option>
      </select></label>
      <label>发放状态<select v-model="filters.status">
        <option value="">全部状态</option><option value="1">发放中</option><option value="0">已停发</option>
      </select></label>
    </template>
    <template #feedback>
      <p v-if="feedback" class="governance-success" role="status">{{ feedback }}</p>
      <p v-if="writeError && !editor && !target" class="notice" role="alert">{{ writeError }}</p>
    </template>
    <thead><tr>
      <th scope="col">模板 ID</th><th scope="col">优惠券名称</th><th scope="col">面额与门槛</th>
      <th scope="col">已领 / 总量</th><th scope="col">发放状态</th><th scope="col">操作</th>
    </tr></thead>
    <tbody>
      <tr v-for="row in result?.records" :key="row.id">
        <td class="operation-id">{{ row.id }}</td>
        <td><strong>{{ row.name }}</strong><small>{{ types[row.type] }} · 领取后 {{ row.validDays }} 天有效</small></td>
        <td>{{ offer(row) }}</td>
        <td>{{ row.issuedNum }} / {{ row.totalNum }}<small>已核销 {{ row.usedNum }} · 剩余 {{ row.remainStock }}</small></td>
        <td><StatusBadge :tone="!row.status ? 'neutral' : row.remainStock ? 'good' : 'pending'">{{ statusLabels[row.status] }}</StatusBadge>
          <small v-if="row.remainStock === 0">已领完</small></td>
        <td class="operation-actions"><ElButton class="action" @click="confirmStatus(row)">{{ row.status ? '停止发放' : '开始发放' }}</ElButton></td>
      </tr>
    </tbody>
    <template #footer>
      <OperationsDialog v-if="editor" title="新增优惠券" submit-label="创建优惠券" :busy="busy" :error="formError || writeError" @submit="create" @close="close">
        <label class="wide">优惠券名称<input v-model="form.name" maxlength="50" :disabled="busy" /></label>
        <label>券类型<select v-model.number="form.type" :disabled="busy">
          <option v-for="id in [1, 2, 3]" :key="id" :value="id">{{ types[id] }}</option>
        </select></label>
        <label>初始发放状态<select v-model.number="form.status" :disabled="busy"><option :value="1">发放中</option><option :value="0">已停发</option></select></label>
        <label v-if="form.type !== 3">门槛金额（元）<input v-model.number="form.threshold" type="number" min="0" step="0.01" :disabled="busy" /></label>
        <label v-if="form.type === 2">折扣（原价 %）<input v-model.number="form.percent" type="number" min="1" max="99" step="1" placeholder="90 表示 9 折" :disabled="busy" /></label>
        <label v-else>立减金额（元）<input v-model.number="form.amount" type="number" min="0.01" step="0.01" :disabled="busy" /></label>
        <p v-if="form.type === 3" class="editor-note">该类型适用于购买次卡。</p>
        <label>发行总量<input v-model.number="form.totalNum" type="number" min="1" max="100000" :disabled="busy" /></label>
        <label>每人限领<input v-model.number="form.perUserLimit" type="number" min="1" max="10" :disabled="busy" /></label>
        <label>领取后有效天数<input v-model.number="form.validDays" type="number" min="1" max="365" :disabled="busy" /></label>
        <label>领取截止（北京时间，可选）<input v-model="form.end" type="datetime-local" :disabled="busy" /></label>
      </OperationsDialog>
      <OperationsDialog v-if="target" :title="target.status ? '确认停止发放' : '确认开始发放'" submit-label="确认变更"
        :busy="busy" :error="writeError" @submit="changeStatus" @close="close">
        <p class="wide"><strong>{{ target.name }}</strong> · ID {{ target.id }} · 剩余 {{ target.remainStock }} 张</p>
        <p v-if="target.status" class="wide editor-note">停止后会员无法新领取，已领取的券仍按原有效期和使用条件处理。</p>
        <p v-else class="wide editor-note">恢复发放按剩余量和原领取截止时间开放。</p>
        <label class="wide">变更原因（可选）<textarea v-model="reason" maxlength="100" :disabled="busy" /></label>
      </OperationsDialog>
    </template>
  </OperationsList>
</template>
