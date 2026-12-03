const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { countdown, shanghaiTime, timestamp } = require('../../../services/transaction-time')
const { bookingStatuses, paymentStatuses, quotedDeadline, cacheDeadline } = require('../../../services/booking-state')
const { load } = require('../../../services/transaction-page')

function validDeadline(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(value)) return ''
  const time = timestamp(value)
  return Number.isFinite(time) && shanghaiTime(time) === value ? value : ''
}

Page({
  data: { order: null, label: '', deadline: '', remaining: '', expired: false, clockReady: false,
    canSubmit: false, loading: false, error: '', paying: false, retrying: false },
  onLoad({ orderNo }) { this.orderNo = orderNo },
  onShow() {
    if (!requireRole(0)) return
    this.deadline = validDeadline(quotedDeadline(this.orderNo))
    this.timer = setInterval(() => this.tick(), 1000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer) },
  onUnload() { this.onHide() },
  showOrder(order) {
    if (order.expireTime !== undefined) {
      this.deadline = validDeadline(order.expireTime)
      cacheDeadline(this.orderNo, this.deadline)
    }
    this.setData({ order, label: paymentStatuses[order.status], bookingLabel: bookingStatuses[order.bookingStatus] })
    this.tick()
  },
  canPayAt(now) {
    return Boolean(this.data.order && this.data.order.status === 0 && this.data.clockReady &&
      this.deadline && now < timestamp(this.deadline))
  },
  tick() {
    const now = serverNow()
    const { clockReady } = this.data
    const expired = Boolean(clockReady && this.deadline && now >= timestamp(this.deadline))
    this.setData({ remaining: clockReady ? countdown(this.deadline, now) : '', expired,
      deadline: this.deadline, canSubmit: this.canPayAt(now) })
    if (expired && !this.checkedExpiry && this.data.order && this.data.order.status === 0 && !this.data.loading && !this.data.paying) {
      this.checkedExpiry = true
      this.refresh()
    }
  },
  refresh() {
    return load(this, async () => {
      this.setData({ clockReady: false, canSubmit: false })
      const [order, clockReady] = await Promise.all([
        request({ path: '/payment/' + encodeURIComponent(this.orderNo) }),
        syncClock().then(() => true, () => false),
      ])
      this.setData({ clockReady })
      if (order.status !== 0) {
        this.operation = null
        this.setData({ retrying: false })
      }
      this.showOrder(order)
    })
  },
  async pay() {
    if (this.data.paying || this.data.loading || !this.canPayAt(serverNow())) return
    if (!this.operation) {
      this.operation = createRequest({ path: '/payment/mock-pay', method: 'POST',
        data: { orderNo: this.orderNo, channel: 1 }, canSend: () => this.canPayAt(serverNow()) })
    }
    this.setData({ paying: true, error: '' })
    try {
      const result = await this.operation()
      this.operation = null
      this.setData({ retrying: false })
      this.showOrder({ ...this.data.order, ...result })
    } catch (error) {
      const retrying = this.canPayAt(serverNow()) && (!error.code || error.code === 1208)
      if (!retrying) this.operation = null
      if ([1404, 1203].includes(error.code)) await this.refresh()
      this.setData({ error: error.message, retrying })
    } finally {
      this.setData({ paying: false })
      this.tick()
    }
  },
  viewBookings() { wx.switchTab({ url: '/pages/member/reservations/index' }) },
})
