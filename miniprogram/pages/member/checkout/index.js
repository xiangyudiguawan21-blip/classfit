const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { cacheDeadline, openPayment } = require('../../../services/booking-state')
const { load } = require('../../../services/transaction-page')

Page({
  data: {
    choices: ['在线支付'], selected: 0, preview: null, cardError: '', error: '', loading: false,
    submitting: false, retrying: false, result: null, duplicate: false,
  },
  onLoad({ scheduleId }) {
    this.scheduleId = scheduleId
    this.cards = []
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
      const cards = []
      let page = 1
      let pages
      do {
        const result = await request({ path: '/card/list', query: { status: 1, page: page++, pageSize: 100 } })
        cards.push(...result.records.filter((card) => card.type === 1 && card.remainCredits > 0))
        pages = result.pages
      } while (page <= pages)
      this.cards = cards
      this.setData({ choices: ['在线支付'].concat(cards.map((card) => card.name + ' · 剩余 ' + card.remainCredits + ' 次')) })
    } catch (error) {
      this.setData({ cardError: '暂时无法读取可用次卡。' + error.message })
    } finally {
      this.setData({ loading: false })
    }
    return this.refresh()
  },
  choose(event) {
    if (this.operation || this.data.loading || this.data.submitting) return
    this.setData({ selected: Number(event.detail.value), duplicate: false })
    return this.refresh()
  },
  payload() {
    const card = this.cards[this.data.selected - 1]
    return { scheduleId: this.scheduleId, ...(card ? { cardId: card.id } : {}) }
  },
  refresh() {
    if (this.operation || this.data.loading) return
    this.setData({ preview: null, duplicate: false })
    return load(this, async () => {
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
