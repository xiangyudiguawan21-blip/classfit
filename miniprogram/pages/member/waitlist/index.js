const { requireRole } = require('../../../services/navigation')
const { listPage, pageUrl, load } = require('../../../services/transaction-page')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { countdown, timestamp, shanghaiTime } = require('../../../services/transaction-time')
const { openPayment } = require('../../../services/booking-state')
const { loadCards, cardChoices, loadCoupons, couponChoices } = require('../../../services/checkout-assets')

function ask(title, content) {
  return new Promise((resolve) => wx.showModal({ title, content, success: ({ confirm }) => resolve(confirm), fail: () => resolve(false) }))
}

function view(row, ready) {
  const locked = row.status === 1 && !row.convertedBookingId
  const value = row.expireAt
  const expires = typeof value === 'string' && /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(value) ? timestamp(value) : NaN
  const valid = Number.isFinite(expires) && shanghaiTime(expires) === value
  const now = serverNow()
  const start = typeof row.startTime === 'string' ? timestamp(row.startTime) : NaN
  const remaining = locked && ready && valid ? countdown(value, now) : ''
  const date = row.startTime?.slice(0, 10)
  const day = date === shanghaiTime(now).slice(0, 10) ? '今天' : date || ''
  return { ...row, timeLabel: row.startTime ? day + ' ' + row.startTime.slice(11, 16) : '', label: row.convertedBookingId ? '已转正' : ['候补中', '已递补', '已取消', '已过期'][row.status],
    active: row.status === 0 || locked, locked, remaining,
    canConfirm: locked && ready && valid && now <= expires && (!Number.isFinite(start) || now < start) }
}

listPage({
  path: '/waitlist/my',
  decorate: (row, page) => view(row, page.clockReady),
  data: { busy: false, message: '', actionError: '', focusId: '', assetId: '', assetLoading: false, cardIndex: 0, couponIndex: 0, cardOptions: [], couponOptions: [], unusable: [] },
  setup(options) {
    const focusId = options.id || ''
    this.setData({ focusId })
    this.confirmations = new Map()
    this.cards = []
    this.coupons = []
  },
  methods: {
    async onShow() {
      if (!requireRole(0)) return
      wx.setNavigationBarTitle?.({ title: this.data.focusId ? '候补详情' : '我的候补' })
      this.setData({ authorized: true })
      this.active = true
      this.clockReady = false
      const clock = syncClock().then(() => { this.clockReady = true; this.tick() }, () => {})
      await this.refresh()
      await clock
      if (this.data.focusId && !this.summaryLoaded) this.loadSummary()
      if (!this.active) return
      this.timer = setInterval(() => this.tick(), 1000)
      this.poller = setInterval(() => this.poll(), 10000)
    },
    async loadSummary() {
      const row = this.data.records[0]
      if (!row?.scheduleId) return
      try {
        const detail = await request({ path: '/schedule/' + encodeURIComponent(row.scheduleId) })
        this.setData({ endTime: detail.endTime?.slice(11, 16) || '' })
        if (detail.courseId) {
          const course = await request({ path: '/course/' + encodeURIComponent(detail.courseId), auth: false })
          this.setData({ photo: course.coverUrl?.trim() || '' })
        }
        this.summaryLoaded = true
      } catch (_) {
        // 场次不可读时继续展示候补记录已有的课程与时间。
      }
    },
    clearPhoto() { this.setData({ photo: '' }) },
    viewBookings() { wx.switchTab({ url: '/pages/member/reservations/index' }) },
    goBooking() { wx.switchTab({ url: '/pages/member/booking/index' }) },
    openRecord(event) {
      wx.navigateTo({ url: pageUrl('member/waitlist', { id: event.currentTarget.dataset.id }) })
    },
    refresh() {
      const { focusId } = this.data
      if (!focusId) return this.fetchPage(1)
      return load(this, async () => {
        let row
        let page = 1
        let pages
        do {
          const result = await request({ path: '/waitlist/my', query: { page: page++, pageSize: 100 } })
          row = result.records.find((item) => item.id === focusId)
          pages = result.pages
        } while (!row && page <= pages)
        this.setData({ records: row ? [view(row, this.clockReady)] : [], more: false })
      })
    },
    refreshPosition() { return this.poll() },
    onHide() {
      this.active = false
      clearInterval(this.timer)
      clearInterval(this.poller)
    },
    onUnload() { this.onHide() },
    tick() {
      if (!this.active || !this.data.records.length) return
      this.setData({ records: this.data.records.map((row) => view(row, this.clockReady)) })
    },
    async poll() {
      if (!this.active || this.data.busy || this.data.loading || this.polling) return
      this.polling = true
      try {
        if (!this.clockReady) this.clockReady = await syncClock().then(() => true, () => false)
        const updates = await Promise.all(this.data.records.filter((row) => row.status === 0 || row.locked)
          .map(async (row) => {
            try {
              const state = await request({ path: '/waitlist/position/' + encodeURIComponent(row.scheduleId) })
              return state.waitlistId === row.id ? [row.id, state] : null
            } catch (error) {
              if (error.code === 1302) return null
              throw error
            }
          }))
        if (!this.active || this.data.busy || this.data.loading) return
        const byId = new Map(updates.filter(Boolean))
        const reconcile = updates.some((update) => !update ||
          (update[1].status === 1 && !update[1].convertedBookingId && !update[1].expireAt))
        if (reconcile) await this.refresh()
        else this.setData({ records: this.data.records.map((row) => view({ ...row, ...byId.get(row.id) }, this.clockReady)) })
      } catch (error) {
        if (this.active) this.setData({ actionError: error.message })
      } finally { this.polling = false }
    },
    async chooseAssets(event) {
      const { id } = event.currentTarget.dataset
      const row = this.data.records.find((item) => item.id === id)
      if (!row || !row.canConfirm || this.data.busy || this.data.assetLoading || this.confirmations.has(id)) return
      this.setData({ assetId: id, assetLoading: true, cardIndex: 0, couponIndex: 0, actionError: '', unusable: [] })
      this.cards = []
      this.coupons = []
      try {
        this.cards = await loadCards()
        await this.refreshCoupons(row)
      } catch (error) {
        this.setData({ actionError: error.message })
      } finally {
        this.setData({ assetLoading: false, cardOptions: cardChoices(this.cards), couponOptions: couponChoices(this.coupons) })
      }
    },
    async refreshCoupons(row) {
      const card = this.cards[this.data.cardIndex - 1]
      this.coupons = []
      this.setData({ couponIndex: 0, couponOptions: couponChoices([]), unusable: [] })
      const result = await loadCoupons(row.scheduleId, card && card.id)
      this.coupons = result.usable
      this.setData({ couponOptions: couponChoices(this.coupons), unusable: result.unusable })
    },
    async chooseCard(event) {
      const row = this.data.records.find((item) => item.id === this.data.assetId)
      if (!row || this.data.busy || this.data.assetLoading || this.confirmations.has(row.id)) return
      this.setData({ cardIndex: Number(event.detail.value), assetLoading: true, actionError: '' })
      try { await this.refreshCoupons(row) }
      catch (error) { this.setData({ actionError: error.message }) }
      finally { this.setData({ assetLoading: false }) }
    },
    chooseCoupon(event) { this.setData({ couponIndex: Number(event.detail.value) }) },
    async confirm(event) {
      const { id } = event.currentTarget.dataset
      const row = this.data.records.find((item) => item.id === id)
      if (this.data.busy || this.data.assetLoading || !row || !view(row, this.clockReady).canConfirm) return
      let operation = this.confirmations.get(id)
      this.setData({ busy: true, actionError: '', message: '' })
      try {
        if (!operation) {
          const card = this.data.assetId === id && this.cards[this.data.cardIndex - 1]
          const coupon = this.data.assetId === id && this.coupons[this.data.couponIndex - 1]
          const agreed = await ask('确认候补名额', row.courseName + ' · 锁位至 ' + row.expireAt +
            '。结算方式：' + (card ? card.name : '在线支付') + (coupon ? ' · ' + coupon.name : '') + '。')
          if (!agreed || !this.active) return
          const path = '/waitlist/' + encodeURIComponent(id) + '/confirm'
          operation = createRequest({ path, method: 'POST', data: { ...(card ? { cardId: card.id } : {}),
            ...(coupon ? { userCouponId: coupon.userCouponId } : {}) },
            canSend: () => this.active && view(row, this.clockReady).canConfirm })
          this.confirmations.set(id, operation)
        }
        const result = await operation()
        this.confirmations.delete(id)
        this.setData({ message: '候补已转正', assetId: '' })
        await this.refresh()
        if (result.needPay) openPayment(result.paymentOrderNo)
        else wx.navigateTo({ url: pageUrl('member/reservation', { id: result.bookingId }) })
      } catch (error) {
        if ((error.code && error.code !== 1208) || serverNow() > timestamp(row.expireAt)) {
          this.confirmations.delete(id)
          await this.refresh()
        }
        this.setData({ actionError: error.message })
      } finally { this.setData({ busy: false }); this.tick() }
    },
    async cancel(event) {
      const { id } = event.currentTarget.dataset
      const row = this.data.records.find((item) => item.id === id)
      if (this.data.busy || !row || !view(row, this.clockReady).active) return
      this.setData({ busy: true, actionError: '', message: '' })
      try {
        if (!await ask('退出候补', row.locked ? '退出将立即释放当前锁位。' : '退出后将失去当前排位。')) return
        await request({ path: '/waitlist/' + encodeURIComponent(id), method: 'DELETE' })
        this.confirmations.delete(id)
        this.setData({ message: '已退出候补' })
      } catch (error) {
        this.setData({ actionError: error.message })
      } finally {
        await this.refresh()
        this.setData({ busy: false })
        this.tick()
      }
    },
  },
})
