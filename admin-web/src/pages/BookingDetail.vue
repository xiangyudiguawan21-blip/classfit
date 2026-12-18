<script lang="ts">
// 仅在内存中保留待核对的申请，切换页面后仍可复用原请求。
const pending = new Map<string, { key: string; data: RefundRequest }>()
</script>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, onBeforeRouteLeave } from 'vue-router'
import { ElButton } from 'element-plus'
import { useSessionStore } from '../stores/session'
import { ApiError, errorMessage } from '../api/client'
import {
  bookingsApi, money, statuses, tones, refundLimit, refundStates,
  type BookingDetail, type RefundRequest, type Receipt,
} from '../api/bookings'
import PanelState from '../components/PanelState.vue'
import RefundDialog from '../components/RefundDialog.vue'
import StatusBadge from '../components/StatusBadge.vue'

const session = useSessionStore()
const token = session.token!
const id = String(useRoute().params.id)
const scope = 'classfit:refund:' + session.admin!.id + '/' + id
const recovering = ref(Boolean(sessionStorage.getItem(scope)))
const controller = new AbortController()
const order = ref<BookingDetail>()
const receipt = ref<Receipt>()
const retry = ref(pending.get(scope))
const busy = ref(false)
const error = ref('')
const notice = ref('')
const dialog = ref(false)
const blocked = ref(false)
const limit = computed(() => order.value ? refundLimit(order.value) : null)
const paymentLabels = ['待支付', '已支付', '已关闭', '已退款']
const payment = computed(() => order.value?.payment)
const refund = computed(() => order.value?.refund)

function clearAttempt() {
  sessionStorage.removeItem(scope)
  recovering.value = false
  pending.delete(scope)
  retry.value = undefined
}

async function read() {
  error.value = ''
  try {
    const current = await bookingsApi.detail(token, id, controller.signal)
    if (current.id !== id) throw new ApiError(-1, '预约编号不匹配，请重新查询。')
    order.value = current
    if (current.refund || current.status === 5 || current.status === 6) {
      clearAttempt()
      blocked.value = true
    }
    return true
  } catch (cause) {
    order.value = undefined
    error.value = errorMessage(cause)
    return false
  }
}

async function refresh(open = false) {
  if (busy.value) return
  busy.value = true
  notice.value = ''
  if (await read() && open) {
    if (blocked.value || limit.value == null) notice.value = '最新状态不可退款，请核对记录。'
    else if (retry.value && Math.round(retry.value.data.amount * 100) > limit.value) {
      notice.value = '可退金额已变化，请先核实原申请。'
    } else dialog.value = true
  }
  busy.value = false
}

async function submit(data: RefundRequest) {
  if (busy.value || !dialog.value || blocked.value || !order.value) return
  busy.value = true
  const status = order.value.status
  const previousLimit = limit.value
  try {
    // 弹窗可能长时间停留，确认时再次读取，变更后必须重新核对。
    if (!await read()) return
    if (blocked.value || status !== order.value.status || limit.value == null || previousLimit !== limit.value) {
      notice.value = '预约状态或可退金额已变化，请重新核对。'
      return
    }
    // 刷新页面后也复用原键。浏览器只保存 UUID 和摘要，不持久化原因和会员资料。
    const bytes = new TextEncoder().encode(JSON.stringify(data))
    const digest = await crypto.subtle.digest('SHA-256', bytes)
    const fingerprint = Array.from(new Uint8Array(digest)).join('-')
    const saved = sessionStorage.getItem(scope)
    const [key, previous] = saved?.split(':') ?? []
    if (saved && previous !== fingerprint) {
      notice.value = '上次申请结果待核实，请使用原金额和原原因重试。'
      return
    }
    const attempt = retry.value ?? { key: key || crypto.randomUUID(), data }
    sessionStorage.setItem(scope, attempt.key + ':' + fingerprint)
    recovering.value = true
    pending.set(scope, attempt)
    retry.value = attempt
    try {
      receipt.value = await bookingsApi.refund(token, id, attempt.data, attempt.key)
      blocked.value = true
      clearAttempt()
      notice.value = '退款申请已受理，请刷新记录查看进度。'
    } catch (cause) {
      if (cause instanceof ApiError && [1001, 1002, 1003, 1203, 1405].includes(cause.code)) {
        blocked.value = cause.code === 1203 || cause.code === 1405
        if (cause.code !== 1001 && cause.code !== 1002) clearAttempt()
        notice.value = cause.code === 1203 ? '该预约已发起退款，请核对退款记录。' : cause.message
      } else {
        notice.value = '本次结果待核实。请先核对最新记录，重试将沿用原申请。'
      }
    }
    if (!controller.signal.aborted && await read() && refund.value) notice.value = ''
  } catch (cause) {
    notice.value = errorMessage(cause)
  } finally {
    dialog.value = false
    busy.value = false
  }
}

onMounted(() => refresh())
onBeforeRouteLeave(() => !busy.value || !dialog.value || !session.authenticated)
onUnmounted(() => controller.abort())
</script>

<template>
  <main>
    <header>
      <h1><i class="slash"></i>预约与退款详情</h1>
      <StatusBadge v-if="order" :tone="tones[order.status]">{{ statuses[order.status] }}</StatusBadge>
      <ElButton class="action refresh" :disabled="busy" @click="refresh()">刷新记录</ElButton>
      <ElButton class="action" @click="$router.push({ name: 'bookings' })">返回预约查询</ElButton>
    </header>
    <p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <p v-if="recovering && !retry && !notice" role="status">上次申请结果待核实，请核对记录并使用原金额和原原因重试。</p>
    <p v-if="receipt" role="status">申请回执 {{ receipt.refundNo }} · {{ money(receipt.refundAmount) }} · 退回卡次 {{ receipt.refundCredits }} · 优惠券{{ receipt.couponReturned ? '退回' : '未退回' }}</p>
    <PanelState :loading="busy && !order" :error="error" @retry="refresh()">
      <template v-if="order">
        <div class="cards">
          <section>
            <h2><i class="slash"></i>预约与履约信息</h2>
            <dl>
              <dt>预约单号</dt><dd>{{ order.orderNo }}</dd>
              <dt>预约 ID</dt><dd>{{ order.id }}</dd>
              <dt>下单时间</dt><dd>{{ order.createTime }}</dd>
              <dt>场次 ID</dt><dd>{{ order.schedule.id }}</dd>
              <dt>课程与教练</dt><dd>{{ order.schedule.courseName }} · {{ order.schedule.coachName }}</dd>
              <dt>所属场馆</dt><dd>{{ order.schedule.venueName }}</dd>
              <dt>起止时间</dt><dd>{{ order.schedule.startTime }}<br />{{ order.schedule.endTime }}</dd>
              <dt>预约会员</dt><dd>{{ order.user.nickname }} · {{ order.user.phone }}</dd>
              <dt>会员 ID</dt><dd>{{ order.user.id }}</dd>
              <dt>信用分</dt><dd>{{ order.user.creditScore ?? '—' }}</dd>
            </dl>
          </section>
          <section>
            <h2><i class="slash"></i>支付与退款信息</h2>
            <dl>
              <dt>支付状态</dt><dd>{{ payment ? paymentLabels[payment.status] : '无支付单' }}</dd>
              <dt>支付单号</dt><dd>{{ payment?.orderNo || '—' }}</dd>
              <dt>支付渠道</dt><dd>{{ payment ? ['—', '模拟支付', '微信支付'][payment.channel] : '—' }}</dd>
              <dt>支付单金额 / 已退</dt><dd>{{ money(payment?.amount) }} / {{ money(payment?.refundAmount) }}</dd>
              <dt>支付时间</dt><dd>{{ payment?.payTime || '—' }}</dd>
              <dt>原价 / 优惠</dt><dd>{{ money(order.totalAmount) }} / {{ money(order.discountAmount) }}</dd>
              <dt>订单金额</dt><dd><strong>{{ money(order.payAmount) }}</strong></dd>
              <dt>会员卡 ID</dt><dd>{{ order.cardId || '—' }}</dd>
              <dt>优惠券 ID</dt><dd>{{ order.userCouponId || '—' }}</dd>
              <dt>退款状态</dt><dd>{{ refund ? refundStates[refund.status] : order.status >= 5 ? statuses[order.status] : '暂无退款记录' }}</dd>
              <template v-if="refund">
                <dt>退款单号</dt><dd>{{ refund.refundNo }}</dd>
                <dt>退款金额</dt><dd>{{ money(refund.amount) }}</dd>
                <dt>退款原因</dt><dd>{{ refund.reason }}</dd>
                <dt>申请时间</dt><dd>{{ refund.applyTime }}</dd>
                <dt>退款时间</dt><dd>{{ refund.refundTime || '—' }}</dd>
              </template>
            </dl>
          </section>
        </div>
        <footer>
          <span>{{ blocked || limit == null ? '当前预约不可再申请退款' : '可退上限 ' + money(limit / 100) }}</span>
          <ElButton class="action action--primary" :disabled="busy || blocked || limit == null" @click="refresh(true)">
            {{ recovering ? '核对原申请' : '发起售后退款' }}
          </ElButton>
        </footer>
        <div class="cards">
          <section>
            <h2><i class="slash"></i>核销记录</h2>
            <dl>
              <dt>核销码</dt><dd>{{ order.checkinCode || '—' }}</dd>
              <dt>核销时间</dt><dd>{{ order.checkinTime || '—' }}</dd>
              <dt>核销方式</dt><dd>{{ order.checkinType ? ['—', '常规核销', '补核销'][order.checkinType] : '—' }}</dd>
              <dt>核销人 ID</dt><dd>{{ order.checkinBy || '—' }}</dd>
              <dt>补核销原因</dt><dd>{{ order.checkinReason || '—' }}</dd>
            </dl>
          </section>
          <section>
            <h2><i class="slash"></i>取消与规则快照</h2>
            <dl>
              <dt>取消时间</dt><dd>{{ order.cancelTime || '—' }}</dd>
              <dt>取消扣费</dt><dd>{{ money(order.cancelPenalty) }}</dd>
              <dt>责任类型</dt><dd>{{ order.liabilityType == null ? '—' : ['用户常规', '教练取消免责', '课程下架免责', '不可抗力免责'][order.liabilityType] }}</dd>
              <template v-for="rule in order.cancelRuleSnapshot" :key="rule.hoursBefore">
                <dt>开课前 {{ rule.hoursBefore }} 小时</dt>
                <dd>扣费 {{ +(rule.feeRatio * 100).toFixed(2) }}% · 扣 {{ rule.deductCredits }} 次</dd>
              </template>
            </dl>
            <p v-if="!order.cancelRuleSnapshot?.length">暂无规则快照</p>
          </section>
        </div>
        <section v-if="order.operationLogs?.length">
          <h2><i class="slash"></i>操作记录</h2>
          <p v-for="(log, i) in order.operationLogs" :key="i">{{ log.createTime }} · {{ log.operatorName }} · {{ log.action }}</p>
        </section>
        <RefundDialog v-if="dialog && limit != null" :order-no="order.orderNo" :limit="limit" :retry="retry?.data"
          :busy="busy" @close="dialog = false" @submit="submit" />
      </template>
    </PanelState>
  </main>
</template>

<style scoped>
main { display: grid; grid-template-columns: minmax(0, 1fr); gap: 16px; padding: 20px; font-size: 13px; }
header, footer, h1, h2 { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
h1 { font-size: 24px; font-weight: 900; }
h2 { font-size: 17px; margin-bottom: 14px; }
h2 .slash { height: 17px; }
header :deep(.refresh) { margin-left: auto; }
header :deep(.el-button + .el-button) { margin-left: 0; }
.cards { display: grid; gap: 16px; grid-template-columns: repeat(2, minmax(0, 1fr)); }
section, footer { padding: 16px 20px; border: 1px solid var(--line); border-radius: 8px; background: var(--surface); overflow-wrap: anywhere; }
footer { justify-content: space-between; }
dl { display: grid; grid-template-columns: auto 1fr; gap: 10px 14px; }
dt { color: var(--muted); }
dd { text-align: right; font-variant-numeric: tabular-nums; }
@media (max-width: 980px) { .cards { grid-template-columns: 1fr; } main { padding: 12px; } }
</style>
