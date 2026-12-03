const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { countdown, timestamp } = require('../../../services/transaction-time')
const { bookingStatuses, paymentStatuses, quotedDeadline, cacheDeadline } = require('../../../services/booking-state')
const { load } = require('../../../services/transaction-page')

Page({
  data: { order: null, label: '', remaining: '', expired: false, loading: false, error: '', paying: false, retrying: false },
  onLoad({ orderNo }) { this.orderNo = orderNo },
  onShow() {
    if (!requireRole(0)) return
    this.deadline = quotedDeadline(this.orderNo)
    this.timer = setInterval(() => this.tick(), 1000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer) },
  onUnload() { this.onHide() },
  showOrder(order) {
    if (order.expireTime) {
      this.deadline = order.expireTime
      cacheDeadline(this.orderNo, this.deadline)
    }
    this.setData({ order, label: paymentStatuses[order.status], bookingLabel: bookingStatuses[order.bookingStatus] })
    this.tick()
  },
  tick() {
    const now = serverNow()
    const expired = Boolean(this.deadline && now > timestamp(this.deadline))
    this.setData({ remaining: countdown(this.deadline, now), expired, deadline: this.deadline || '' })
    if (expired && !this.checkedExpiry && this.data.order && this.data.order.status === 0 && !this.data.loading && !this.data.paying) {
      this.checkedExpiry = true
      this.refresh()
    }
  },
  refresh() {
    return load(this, async () => {
      const order = await request({ path: '/payment/' + encodeURIComponent(this.orderNo) })
      if (order.status !== 0) {
        this.operation = null
        this.setData({ retrying: false })
      }
      this.showOrder(order)
    })
  },
  async pay() {
    if (this.data.paying || this.data.loading || !this.data.order || this.data.order.status !== 0) return
    if (this.data.expired && !this.operation) return
    if (!this.operation) {
      this.operation = createRequest({ path: '/payment/mock-pay', method: 'POST', data: { orderNo: this.orderNo, channel: 1 } })
    }
    this.setData({ paying: true, error: '' })
    try {
      const result = await this.operation()
      this.operation = null
      this.setData({ retrying: false })
      this.showOrder({ ...this.data.order, ...result })
    } catch (error) {
      const retrying = !error.code || error.code === 1208
      if (!retrying) this.operation = null
      if ([1404, 1203].includes(error.code)) await this.refresh()
      this.setData({ error: error.message, retrying })
    } finally {
      this.setData({ paying: false })
    }
  },
  viewBookings() { wx.switchTab({ url: '/pages/member/reservations/index' }) },
})
