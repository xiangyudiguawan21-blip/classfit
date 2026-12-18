const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { countdown, timestamp, validDeadline } = require('../../../services/transaction-time')
const { bookingStatuses, paymentStatuses, cacheDeadline, quotedDeadline, cacheCardOrder, syncCardPayment } = require('../../../services/booking-state')
const { load, pageUrl, openPage } = require('../../../services/transaction-page')


Page({
  data: { order: null, label: '', pending: false, deadline: '', remaining: '', expired: false, clockReady: false,
    canSubmit: false, loading: false, error: '', paying: false, retrying: false },
  onLoad({ orderNo, groupBuyId, paymentOrderId }) {
    Object.assign(this, { orderNo, groupBuyId, paymentOrderId })
  },
  onShow() {
    if (!requireRole(0)) return
    this.timer = setInterval(() => this.tick(), 1000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer) },
  onUnload() { this.onHide() },
  showOrder(order, group = this.group) {
    const cardPurchase = order.bizType === 1
    const groupPurchase = order.bizType === 3
    const member = group?.members.find((item) => item.paymentOrderId === this.paymentOrderId &&
      item.paymentOrderNo === this.orderNo && item.userId === requireRole(0)?.userId)
    const groupActive = groupPurchase && group?.status === 0 && member?.status === 0 && !member.paid
    const pending = order.status === 0 && (groupPurchase ? Boolean(groupActive) : cardPurchase ? order.cardStatus === 0 :
      order.bizType === 2 && order.bookingStatus === 0)
    // 购卡截止取 3.7.3 的 payExpireTime。3.5.2 的 expireTime 专用于普通约课。
    const deadline = pending ? validDeadline(groupPurchase ? member?.payExpireTime : cardPurchase ? quotedDeadline(this.orderNo) : order.expireTime) : ''
    cacheDeadline(this.orderNo, deadline)
    if (cardPurchase && !pending && order.bizId) cacheCardOrder(order.bizId, null)
    if (!pending) {
      this.operation = null
      this.setData({ retrying: false })
    }
    const scope = { 1: '会员卡订单支付', 2: '预约订单支付', 3: '拼团订单支付' }[order.bizType] || '订单支付'
    this.setData({
      order, pending, deadline, cardPurchase, groupPurchase, scope, amount: Number(order.amount).toFixed(2),
      groupDeadline: groupPurchase ? validDeadline(group?.expireTime) : '',
      label: paymentStatuses[order.status],
      cardLabel: ['未生效', '可用', '已用完', '已过期', '已退款'][order.cardStatus] || '',
      bookingLabel: bookingStatuses[order.bookingStatus] || '',
    })
    this.tick()
  },
  canPayAt(now) {
    const { pending, deadline, clockReady } = this.data
    const { groupPurchase, groupDeadline } = this.data
    return Boolean(pending && clockReady && deadline && now < timestamp(deadline) &&
      (!groupPurchase || (groupDeadline && now < timestamp(groupDeadline))))
  },
  tick() {
    const now = serverNow()
    const { clockReady, deadline, loading, paying } = this.data
    const expired = Boolean(clockReady && deadline && now >= timestamp(deadline))
    const activity = this.data.groupDeadline
    const activityExpired = Boolean(clockReady && activity && now >= timestamp(activity))
    this.setData({ remaining: clockReady ? countdown(deadline, now) : '',
      groupRemaining: clockReady ? countdown(activity, now) : '', expired, activityExpired, canSubmit: this.canPayAt(now) })
    if ((expired || (this.data.pending && activityExpired)) && !this.checkedExpiry && !loading && !paying) {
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
      this.group = order.bizType === 3 && this.groupBuyId ?
        await request({ path: '/group-buy/' + encodeURIComponent(this.groupBuyId) }) : null
      if (order.bizType === 1 && order.status === 0 && order.cardStatus === 0 && order.bizId) {
        try {
          const card = await request({ path: '/card/' + encodeURIComponent(order.bizId) })
          const resumable = syncCardPayment(card)
          if (Object.prototype.hasOwnProperty.call(card, 'paymentOrderNo') && resumable !== this.orderNo) {
            cacheDeadline(this.orderNo, null)
          }
          this.subjectRequested = true
          this.setData({ subject: card.name || '' })
        } catch (_) {
          // Preserve existing local recovery when the detail request is temporarily unavailable.
        }
      }
      this.showOrder(order)
      if (this.group?.courseName) this.setData({ subject: this.group.courseName })
      else if (order.bizId && !this.subjectRequested && [1, 2].includes(order.bizType)) {
        this.subjectRequested = true
        const resource = order.bizType === 1 ? 'card' : 'booking'
        request({ path: '/' + resource + '/' + encodeURIComponent(order.bizId) })
          .then((detail) => this.setData({ subject: detail.name || detail.schedule?.courseName || '' }), () => {})
      }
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
  openPage,
  viewGroup() {
    if (wx.navigateBack && getCurrentPages().length > 1) return wx.navigateBack()
    wx.redirectTo({ url: this.groupBuyId ? pageUrl('member/group', { id: this.groupBuyId }) : pageUrl('member/groups', {}) })
  },
  viewCard() {
    const cardId = this.data.order && this.data.order.bizId
    wx.redirectTo({ url: cardId ? pageUrl('member/card', { id: cardId }) : pageUrl('member/cards', {}) })
  },
  viewBookings() { wx.switchTab({ url: '/pages/member/reservations/index' }) },
})
