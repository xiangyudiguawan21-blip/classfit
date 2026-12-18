<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElButton, ElDialog, ElInput } from 'element-plus'
import { money, type RefundRequest } from '../api/bookings'

const props = defineProps<{ orderNo: string; limit: number; retry?: RefundRequest; busy: boolean }>()
const emit = defineEmits<{ close: []; submit: [request: RefundRequest] }>()
const partial = ref(false)
const amount = ref('')
const reason = ref('')
const confirmation = ref(props.retry)
const error = ref('')
const max = computed(() => props.limit / 100)

function review() {
  const cents = partial.value ? Math.round(Number(amount.value) * 100) : props.limit
  if (partial.value && (!/^\d+(\.\d{1,2})?$/.test(amount.value) || cents <= 0 || cents >= props.limit)) {
    error.value = '部分退款须大于零且低于可退上限，最多两位小数。'
    return
  }
  if (!reason.value.trim()) {
    error.value = '请填写退款原因。'
    return
  }
  error.value = ''
  confirmation.value = { amount: cents / 100, reason: reason.value.trim() }
}
</script>

<template>
  <ElDialog :model-value="true" :title="confirmation ? '确认售后退款' : '发起售后退款'"
    width="min(480px, calc(100vw - 28px))" align-center :close-on-click-modal="false"
    :show-close="!busy" :close-on-press-escape="!busy" @update:model-value="emit('close')">
    <div class="edit-fields">
      <p class="wide">预约单号 {{ orderNo }} · 可退上限 {{ money(max) }}</p>
      <template v-if="confirmation">
        <strong class="wide">本次退款 {{ money(confirmation.amount) }}</strong>
        <p class="wide">原因：{{ confirmation.reason }}</p>
        <p class="wide">提交后将退回符合条件的卡次和优惠券。部分退款后也无法再次申请。</p>
      </template>
      <template v-else>
        <label class="wide">退款方式
          <select v-model="partial">
            <option :value="false">{{ limit ? '全额退款' : '仅退回可用权益' }}</option>
            <option v-if="limit > 1" :value="true">部分退款</option>
          </select>
        </label>
        <label v-if="partial" class="wide">退款金额（元）<input v-model.trim="amount" inputmode="decimal" /></label>
        <label class="wide">退款原因（必填）
          <ElInput v-model="reason" type="textarea" :rows="3" :maxlength="200" placeholder="请填写退款原因，最多 200 字" />
        </label>
        <p v-if="error" class="wide notice" role="alert">{{ error }}</p>
      </template>
    </div>
    <template #footer>
      <ElButton class="action" :disabled="busy" @click="emit('close')">取消</ElButton>
      <ElButton v-if="confirmation && !retry" class="action" :disabled="busy" @click="confirmation = undefined">修改</ElButton>
      <ElButton v-if="confirmation" class="action action--primary" :loading="busy" @click="emit('submit', confirmation)">
        {{ retry ? '重试原申请' : '确认退款' }}
      </ElButton>
      <ElButton v-else class="action action--primary" @click="review">下一步</ElButton>
    </template>
  </ElDialog>
</template>
