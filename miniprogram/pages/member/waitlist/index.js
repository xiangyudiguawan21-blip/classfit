const { requireRole } = require('../../../services/navigation')
const { listPage, pageUrl } = require('../../../services/transaction-page')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { countdown, timestamp } = require('../../../services/transaction-time')
const { openPayment } = require('../../../services/booking-state')

function ask(title, content) {
  return new Promise((resolve) => wx.showModal({ title, content, success: ({ confirm }) => resolve(confirm), fail: () => resolve(false) }))
}

function view(row, ready) {
  const locked = row.status === 1 && !row.convertedBookingId
  const expires = typeof row.expireAt === 'string' ? timestamp(row.expireAt) : NaN
  const remaining = locked && ready && Number.isFinite(expires) ? countdown(row.expireAt, serverNow()) : ''
  return { ...row, label: row.convertedBookingId ? '已转正' : ['候补中', '已递补', '已取消', '已过期'][row.status],
    active: row.status === 0 || locked, locked, remaining,
    canConfirm: locked && ready && Number.isFinite(expires) && serverNow() <= expires }
}

listPage({
  path: '/waitlist/my',
  decorate: (row, page) => view(row, page.clockReady),
  data: { busy: false, message: '', actionError: '', focusId: '' },
  setup(options) { this.setData({ focusId: options.id || '' }); this.confirmations = new Map() },
  methods: {
    async onShow() {
      if (!requireRole(0)) return
      this.setData({ authorized: true })
      this.active = true
      this.clockReady = false
      const clock = syncClock().then(() => { this.clockReady = true; this.tick() }, () => {})
      await this.refresh()
      await clock
      if (!this.active) return
      this.timer = setInterval(() => this.tick(), 1000)
      this.poller = setInterval(() => this.poll(), 10000)
      await this.offer()
    },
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
        this.setData({ records: this.data.records.map((row) => view({ ...row, ...byId.get(row.id) }, this.clockReady)) })
        await this.offer()
      } catch (error) {
        if (this.active) this.setData({ actionError: error.message })
      } finally { this.polling = false }
    },
    async offer() {
      if (!this.active || this.offered || this.data.busy) return
      const row = this.data.records.find((item) => item.canConfirm && item.id === this.data.focusId) ||
        this.data.records.find((item) => item.canConfirm)
      if (row) { this.offered = true; await this.confirm({ currentTarget: { dataset: { id: row.id } } }) }
    },
    async confirm(event) {
      const { id } = event.currentTarget.dataset
      const row = this.data.records.find((item) => item.id === id)
      if (this.data.busy || !row || !view(row, this.clockReady).canConfirm) return
      let operation = this.confirmations.get(id)
      this.setData({ busy: true, actionError: '', message: '' })
      try {
        if (!operation) {
          const agreed = await ask('确认候补名额', row.courseName + ' · 锁位至 ' + row.expireAt + '。确认后生成预约，可继续在线支付。')
          if (!agreed || !this.active) return
          const path = '/waitlist/' + encodeURIComponent(id) + '/confirm'
          operation = createRequest({ path, method: 'POST', data: {},
            canSend: () => this.active && this.clockReady && serverNow() <= timestamp(row.expireAt) })
          this.confirmations.set(id, operation)
        }
        const result = await operation()
        this.confirmations.delete(id)
        this.setData({ message: '候补已转正' })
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
