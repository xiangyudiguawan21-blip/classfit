const env = require('../../../config/env')
const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime, countdown } = require('../../../services/transaction-time')
const { checkinType, scannedCode, windows } = require('../../../services/checkin-window')
const { getSession } = require('../../../services/session')
const { bookingStatuses } = require('../../../services/booking-state')
const { listPage } = require('../../../services/transaction-page')

const filters = ['已确认 / 已完成', '已确认', '已完成', '已爽约']
const states = [undefined, 1, 3, 4]
const studentsPath = (page) => '/coach/schedule/' + encodeURIComponent(page.queryOptions.id) + '/students'

function regularWindow(bounds) {
  const opens = shanghaiTime(bounds.opens)
  const ends = shanghaiTime(bounds.regularEnd)
  const start = opens.slice(11, 16)
  const end = ends.slice(11, 16)
  return opens.slice(0, 10) === ends.slice(0, 10) ? start + '–' + end : opens.slice(5, 16) + ' 至 ' + ends.slice(5, 16)
}

listPage({
  role: 1,
  path: studentsPath,
  data: { session: null, mode: 0, checking: false, rosterLoading: false, pendingStudent: null, mockScan: env.USE_MOCK && env.MOCK_TRANSACTION_SCENARIO === 'coach-teaching', filters, filter: 0, code: '', reason: '', actionError: '', submitting: false, makeup: null, result: null },
  query: (page) => ({ status: states[page.data.filter], pageSize: 20 }),
  decorate(row) {
    const self = row.userId === getSession()?.userId
    return {
      ...row, self, displayName: self ? '本人预约' : row.nickname ? Array.from(row.nickname)[0] + ' *' : '会员',
      label: self ? '不可自行核销' : row.status === 1 ? '待核销' : row.status === 3 ? '已核销' : bookingStatuses[row.status],
      tone: self ? '' : row.status === 1 ? 'pending' : row.status === 3 ? 'checked' : '',
    }
  },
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
      if (!this.data.authorized || this.schedulePending || this.data.rosterLoading) return
      this.schedulePending = true
      try {
        const id = encodeURIComponent(this.queryOptions.id)
        const session = await request({ path: '/schedule/' + id })
        const bounds = windows(session.startTime)
        this.setData({
          session,
          slotLabel: session.startTime.slice(0, 10) + ' · ' + [session.startTime, session.endTime].filter(Boolean).map((time) => time.slice(11, 16)).join('–') +
            (session.venueName ? ' · ' + session.venueName : ''),
          regularWindow: regularWindow(bounds),
          makeupEnd: shanghaiTime(bounds.makeupEnd).slice(0, 16),
        })
        this.tick()
        await this.loadRoster(1)
      } catch (error) {
        this.setData({ session: null, mode: 0, pendingStudent: null, error: error.message })
      } finally {
        this.schedulePending = false
      }
    },
    tick() {
      const { session } = this.data
      const now = serverNow()
      const mode = session && session.status !== 4 ? checkinType(session.startTime, now) : 0
      const currentTime = shanghaiTime(now).slice(11, 16)
      const updates = {}
      if (mode !== this.data.mode) updates.mode = mode
      if (this.data.checking) {
        const { opens, regularEnd } = windows(session?.startTime)
        const remaining = mode === 1 ? countdown(shanghaiTime(regularEnd), now) || '00:00:00' : ''
        const remainingDegrees = mode === 1 ? Math.ceil(360 * (regularEnd - now) / (regularEnd - opens)) : 0
        Object.assign(updates, { currentTime, remaining, remainingDegrees })
      }
      if (Object.keys(updates).length) this.setData(updates)
      return mode
    },
    chooseStatus(event) {
      if (this.data.rosterLoading || this.schedulePending || this.data.submitting) return
      this.setData({ filter: Number(event.detail.value), records: [], more: false, rosterStats: null })
      return this.loadRoster(1)
    },
    loadMore() { return this.loadRoster(this.pageNumber + 1) },
    async loadRoster(page) {
      if (this.data.rosterLoading) return
      this.setData({ rosterLoading: true, pendingStudent: null })
      try {
        await this.fetchPage(page)
        const { records, filter, more, error } = this.data
        const isEligible = (row) => row.status === 1 && row.userId !== getSession()?.userId
        const waiting = records.filter(isEligible)
        const completeRoster = !filter && !more && !error
        this.setData({ rosterStats: completeRoster ? {
          waiting: waiting.length,
          checked: records.filter((row) => row.status === 3).length,
        } : null })
        if (error) return
        let pendingStudent = waiting[0]
        if (!pendingStudent && !completeRoster && !(filter === 1 && !more)) {
          const pending = await request({ path: studentsPath(this), query: { status: 1, pageSize: 20 } })
          pendingStudent = pending.records.find(isEligible)
        }
        this.setData({ pendingStudent: pendingStudent || null })
      } catch (error) {
        this.setData({ error: error.message })
      } finally {
        this.setData({ rosterLoading: false })
      }
    },
    enterCheckin() {
      if (this.tick() !== 1 || this.schedulePending || this.data.rosterLoading || this.data.submitting || !this.data.pendingStudent) return
      this.setData({ checking: true, actionError: '' })
      this.tick()
      wx.setNavigationBarTitle?.({ title: '课程核销' })
      wx.pageScrollTo?.({ scrollTop: 0, duration: 0 })
    },
    backToRoster() {
      if (this.data.submitting) return
      this.setData({ checking: false, actionError: '', code: '' })
      wx.setNavigationBarTitle?.({ title: '学员名单' })
    },
    backToTeaching() {
      if (getCurrentPages().slice(-2, -1)[0]?.route === 'pages/coach/workbench/index') wx.navigateBack()
      else wx.redirectTo({ url: '/pages/coach/workbench/index' })
    },
    setCode(event) { this.setData({ code: event.detail.value, actionError: '' }) },
    setReason(event) { this.setData({ reason: event.detail.value, actionError: '' }) },
    submitCode() { return this.useCode(this.data.code.trim()) },
    scan() {
      if (this.tick() !== 1 || this.data.submitting || this.scanning) return
      if (this.data.mockScan) {
        const code = this.data.pendingStudent?.checkinCode
        if (code) this.fillScannedCode(code)
        else this.setData({ actionError: '当前名单没有可用于模拟扫码的待核销学员。' })
        return
      }
      this.scanning = true
      return new Promise((resolve) => wx.scanCode({
        onlyFromCamera: true,
        scanType: ['qrCode'],
        success: (event) => { this.fillScannedCode(event.result || ''); resolve() },
        fail: () => { this.setData({ actionError: '扫码未完成，可重试或输入核销码。' }); resolve() },
        complete: () => { this.scanning = false },
      }))
    },
    fillScannedCode(raw) {
      const code = scannedCode(raw)
      if (!code) {
        this.setData({ actionError: '未识别到 ClassFit 核销码，请重扫或手动输入。' })
        return
      }
      this.setData({ code, actionError: '' })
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
      if (row && row.status === 1 && !row.self) this.setData({ makeup: row, reason: '', actionError: '' })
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
        this.setData({ actionError: reason ? '原因太长了，请简短说明后再提交。' : '请填写原因' })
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
        if (this.data.checking) {
          this.setData({ checking: false })
          wx.setNavigationBarTitle?.({ title: '学员名单' })
          wx.pageScrollTo?.({ scrollTop: 0, duration: 0 })
        }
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
