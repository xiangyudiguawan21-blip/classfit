const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime } = require('../../../services/transaction-time')
const { checkinType, scannedCode, windows } = require('../../../services/checkin-window')
const { bookingStatuses } = require('../../../services/booking-state')
const { listPage } = require('../../../services/transaction-page')

const filters = ['已确认 / 已完成', '已确认', '已完成', '已爽约']
const states = [undefined, 1, 3, 4]

listPage({
  role: 1,
  path: (page) => '/coach/schedule/' + encodeURIComponent(page.queryOptions.id) + '/students',
  data: { session: null, mode: 0, filters, filter: 0, code: '', reason: '', actionError: '', submitting: false, makeup: null, result: null },
  query: (page) => ({ status: states[page.data.filter], pageSize: 20 }),
  decorate: (row) => ({ ...row, label: bookingStatuses[row.status] }),
  methods: {
    async onShow() {
      const session = requireRole(1)
      this.setData({ authorized: Boolean(session) })
      if (!session) return
      this.timer = setInterval(() => this.tick(), 1000)
      await this.refresh()
    },
    onHide() { clearInterval(this.timer) },
    onUnload() { this.onHide() },
    async refresh() {
      if (!this.data.authorized || this.schedulePending) return
      this.schedulePending = true
      try {
        const id = encodeURIComponent(this.queryOptions.id)
        const session = await request({ path: '/schedule/' + id })
        const bounds = windows(session.startTime)
        this.setData({
          session, opening: shanghaiTime(bounds.opens),
          regularEnd: shanghaiTime(bounds.regularEnd), makeupEnd: shanghaiTime(bounds.makeupEnd),
        })
        this.tick()
        await this.fetchPage(1)
      } catch (error) {
        this.setData({ session: null, mode: 0, error: error.message })
      } finally {
        this.schedulePending = false
      }
    },
    tick() {
      const { session } = this.data
      const mode = session ? checkinType(session.startTime, serverNow()) : 0
      if (mode !== this.data.mode) this.setData({ mode })
      return mode
    },
    chooseStatus(event) {
      if (this.data.loading || this.schedulePending) return
      this.setData({ filter: Number(event.detail.value), records: [], more: false })
      return this.fetchPage(1)
    },
    setCode(event) { this.setData({ code: event.detail.value }) },
    setReason(event) { this.setData({ reason: event.detail.value }) },
    submitCode() { return this.useCode(this.data.code.trim()) },
    scan() {
      if (this.tick() !== 1 || this.data.submitting || this.scanning) return
      this.scanning = true
      return new Promise((resolve) => wx.scanCode({
        onlyFromCamera: true,
        scanType: ['qrCode'],
        success: (event) => resolve(this.useCode(event.result || '')),
        fail: () => { this.setData({ actionError: '扫码未完成，可重试或输入核销码。' }); resolve() },
        complete: () => { this.scanning = false },
      }))
    },
    useCode(raw) {
      if (this.tick() !== 1) {
        this.setData({ actionError: '常规核销窗口已关闭，请检查场次时间。' })
        return
      }
      const code = scannedCode(raw)
      if (!code) {
        this.setData({ actionError: '请输入 8 位核销码或扫描 ClassFit 核销二维码。' })
        return
      }
      return this.checkin({ checkinCode: code, checkinType: 1 })
    },
    openMakeup(event) {
      if (this.tick() !== 2 || this.data.submitting) return
      const row = this.data.records.find((item) => item.bookingId === event.currentTarget.dataset.id)
      if (row && row.status === 1) this.setData({ makeup: row, reason: '', actionError: '' })
    },
    closeMakeup() {
      if (!this.data.submitting) this.setData({ makeup: null, reason: '', actionError: '' })
    },
    submitMakeup() {
      if (!this.data.makeup) return
      if (this.tick() !== 2) {
        this.setData({ actionError: '当前已不在补核销窗口内。' })
        return
      }
      const reason = this.data.reason.trim()
      if (!reason || reason.length > 255) {
        this.setData({ actionError: '请填写 1–255 字符的补核销原因。' })
        return
      }
      return this.checkin({ bookingId: this.data.makeup.bookingId, checkinType: 2, reason })
    },
    async checkin(fields) {
      if (this.data.submitting) return
      this.setData({ submitting: true, actionError: '', result: null })
      try {
        const result = await request({
          path: '/coach/checkin', method: 'POST', data: { scheduleId: this.queryOptions.id, ...fields },
        })
        this.setData({ result, makeup: null, reason: '', code: '' })
        await this.refresh()
      } catch (error) {
        const stateChanged = [1203, 1207, 1405].includes(error.code)
        if (stateChanged || !error.code) {
          if (stateChanged) this.setData({ makeup: null, reason: '' })
          await this.refresh()
        }
        this.setData({ actionError: error.message })
      } finally {
        this.setData({ submitting: false })
      }
    },
  },
})
