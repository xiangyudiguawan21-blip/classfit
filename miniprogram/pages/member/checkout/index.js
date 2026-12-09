const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { cacheDeadline, openPayment } = require('../../../services/booking-state')
const { load } = require('../../../services/transaction-page')
const { loadCards, cardChoices, loadCoupons, couponChoices } = require('../../../services/checkout-assets')

Page({
  data: {
    choices: ['在线支付'], selected: 0, preview: null, cardError: '', error: '', loading: false,
    couponOptions: ['不使用优惠券'], couponSelected: 0, unusable: [], couponError: '',
    submitting: false, retrying: false, result: null, duplicate: false,
  },
  onLoad({ scheduleId }) {
    this.scheduleId = scheduleId
    this.cards = []
    this.coupons = []
  },
  onShow() {
    if (!requireRole(0) || this.initialized) return
    this.initialized = true
    return this.refreshCards()
  },
  async refreshCards() {
    if (this.data.loading || this.operation) return
    this.setData({ loading: true, cardError: '' })
    try {
      const selectedId = this.cards[this.data.selected - 1]?.id
      this.cards = await loadCards()
      this.setData({ choices: cardChoices(this.cards), selected: this.cards.findIndex((card) => card.id === selectedId) + 1 })
    } catch (error) {
      this.setData({ cardError: '暂时无法读取可用会员卡。' + error.message })
    } finally {
      this.setData({ loading: false })
    }
    return this.refresh(true)
  },
  choose(event) {
    if (this.operation || this.data.loading || this.data.submitting) return
    this.setData({ selected: Number(event.detail.value), couponSelected: 0, duplicate: false })
    return this.refresh(true)
  },
  chooseCoupon(event) {
    if (this.operation || this.data.loading || this.data.submitting || this.data.selected) return
    this.setData({ couponSelected: Number(event.detail.value), duplicate: false })
    return this.refresh()
  },
  refreshAll() { return this.refresh(true) },
  async fetchCoupons() {
    if (this.data.selected) {
      this.coupons = []
      this.setData({ couponOptions: couponChoices([]), couponSelected: 0, unusable: [], couponError: '' })
      return
    }
    const previous = this.coupons[this.data.couponSelected - 1]?.userCouponId
    try {
      const result = await loadCoupons(this.scheduleId)
      this.coupons = result.usable
      this.setData({ couponOptions: couponChoices(this.coupons), couponSelected: this.coupons
        .findIndex((coupon) => coupon.userCouponId === previous) + 1, unusable: result.unusable, couponError: '' })
    } catch (error) {
      this.coupons = []
      this.setData({ couponOptions: couponChoices([]), couponSelected: 0, unusable: [], couponError: error.message })
    }
  },
  payload() {
    const card = this.cards[this.data.selected - 1]
    const coupon = card ? null : this.coupons[this.data.couponSelected - 1]
    return { scheduleId: this.scheduleId, ...(card ? { cardId: card.id } : {}),
      ...(coupon ? { userCouponId: coupon.userCouponId } : {}) }
  },
  refresh(reloadCoupons = false) {
    if (this.operation || this.data.loading) return
    this.setData({ preview: null, duplicate: false })
    return load(this, async () => {
      if (reloadCoupons === true) await this.fetchCoupons()
      let preview
      try {
        preview = await request({ path: '/booking/preview', method: 'POST', data: this.payload() })
      } catch (error) {
        this.setData({ duplicate: error.code === 1203 })
        throw error
      }
      this.setData({
        preview, duplicate: preview.failCode === 1203,
        error: preview.canBook ? '' : preview.failMsg || '该场次暂不可约',
      })
    })
  },
  async submit() {
    if (this.data.loading || this.data.submitting || this.data.result || this.data.duplicate) return
    if (!this.operation && !(this.data.preview && this.data.preview.canBook)) return
    if (!this.operation) {
      this.operation = createRequest({ path: '/booking', method: 'POST', data: { ...this.payload(), source: 'miniapp' } })
    }
    this.setData({ submitting: true, error: '' })
    try {
      const result = await this.operation()
      this.operation = null
      this.setData({ result, retrying: false })
      if (result.needPay) {
        cacheDeadline(result.paymentOrderNo, result.expireTime)
        openPayment(result.paymentOrderNo, true)
      }
    } catch (error) {
      const retrying = !error.code || error.code === 1208
      if (!retrying) this.operation = null
      this.setData({
        error: error.message, retrying, duplicate: error.code === 1203,
        preview: retrying ? this.data.preview : null,
      })
    } finally {
      this.setData({ submitting: false })
    }
  },
  viewBookings() { wx.switchTab({ url: '/pages/member/reservations/index' }) },
  viewPayment() {
    if (this.data.result && this.data.result.needPay) openPayment(this.data.result.paymentOrderNo, true)
  },
})
