const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { countdown, shanghaiTime, weekDates } = require('../../../services/transaction-time')
const { unreadCount } = require('../../../services/notifications')
const { load, openPage, pageUrl } = require('../../../services/transaction-page')

const types = ['全部', '瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他']
async function loadCourseCovers() {
  const covers = new Map()
  let page = 1
  let pages = 1
  while (page <= pages) {
    const result = await request({ path: '/course/list', query: { page, pageSize: 100 }, auth: false })
    for (const course of result.records) {
      if (course.coverUrl?.trim()) covers.set(course.id, course.coverUrl.trim())
    }
    pages = result.pages
    page += 1
  }
  return covers
}

Page({
  data: { authorized: false, topInset: 48, contentHeight: 0, nickname: '', upcoming: [], sessions: [], dates: [], types, selectedDate: "", selectedType: 0, scheduleError: "", loading: false, error: '' },
  onLoad() {
    const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync?.()
    const capsule = wx.getMenuButtonBoundingClientRect?.()
    const topInset = Math.max((info?.statusBarHeight || 0) + 8, capsule?.bottom || 48)
    const contentHeight = info?.windowHeight ? Math.max(0, info.windowHeight - topInset) : 0
    this.setData({ topInset, contentHeight })
  },
  onShow() {
    const session = requireRole(0)
    this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '' })
    if (!session) return
    unreadCount().catch(() => {})
    syncClock().then(() => this.tick(), () => {})
    this.timer = setInterval(() => this.tick(), 1000)
    this.clockTimer = setInterval(() => syncClock().catch(() => {}), 30000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer); clearInterval(this.clockTimer) },
  onResize() { this.onLoad() },
  onUnload() { this.onHide() },
  refresh() {
    return load(this, async () => {
      this.courseCovers = null
      const now = serverNow()
      const dates = weekDates(now)
      if (!this.data.selectedDate) this.setData({ dates, selectedDate: shanghaiTime(now).slice(0, 10) })
      await this.listSessions()
      this.tick()
    })
  },
  async listSessions() {
    const { selectedDate: date, selectedType: type } = this.data
    const token = {}
    this.sessionQuery = token
    this.upcoming = []
    this.setData({ scheduleError: '', saleError: '', sessions: [], upcoming: [] })
    await Promise.all([this.loadSessions(date, type, token), this.loadUpcoming(type, token)])
  },
  async loadUpcoming(type, token) {
    try {
      const { list } = await request({ path: '/schedule/onsale', auth: false, query: { type: type || undefined, limit: 10 } })
      if (this.sessionQuery !== token) return
      this.upcoming = list.filter((row) => !type || row.courseType === type)
      this.tick()
      await this.applyCourseCovers('upcoming', this.upcoming, token)
    } catch (error) {
      if (this.sessionQuery === token) this.setData({ saleError: error.message })
    }
  },
  async loadSessions(date, type, token) {
    try {
      const { records: venues } = await request({ path: '/venue/list', query: { page: 1, pageSize: 100 } })
      const lists = await Promise.all(venues.map(({ id: venueId }) =>
        request({ path: '/schedule/list', query: { venueId, date, type: type || undefined, pageSize: 100 } })))
      if (this.sessionQuery !== token) return
      const today = shanghaiTime(serverNow()).slice(0, 10)
      const closed = (row) => Number([3, 4].includes(row.status))
      const rows = lists.flatMap((result) => result.records)
      const sessions = [...new Map(rows.map((row) => [row.id, row])).values()]
        .sort((a, b) => (date === today ? closed(a) - closed(b) : 0) || a.startTime.localeCompare(b.startTime))
        .map((row) => ({ ...row, displayTime: row.startTime.slice(11, 16),
          priceLabel: Number(row.price).toFixed(2),
          stockLabel: [0, 3, 4].includes(row.status) ? ['未开售', '', '', '已结束', '已取消'][row.status] :
            row.remain > 0 ? '余 ' + row.remain + ' 位' : '已满' }))
      this.setData({ sessions })
      this.tick()
      if (sessions.length) await this.applyCourseCovers('sessions', sessions, token)
    } catch (error) {
      if (this.sessionQuery === token) this.setData({ scheduleError: error.message })
    }
  },
  async applyCourseCovers(section, rows, token) {
    if (!rows.length) return
    if (!this.courseCovers) {
      const pending = loadCourseCovers().catch(() => {
        if (this.courseCovers === pending) this.courseCovers = null
        return new Map()
      })
      this.courseCovers = pending
    }
    const covers = await this.courseCovers
    if (this.sessionQuery === token) {
      if (section === 'upcoming') {
        this.upcoming = rows.map((row) => ({ ...row, courseCover: covers.get(row.courseId) || '' }))
        this.tick()
      } else {
        this.setData({ sessions: rows.map((row) => ({ ...row, courseCover: covers.get(row.courseId) || '' })) })
      }
    }
  },
  photoFailed(event) {
    const { id, source, section } = event.currentTarget.dataset
    const index = this.data[section].findIndex((row) => row.id === id && row.courseCover === source)
    if (index < 0) return
    if (section === 'upcoming') {
      this.upcoming = this.upcoming.map((row) => row.id === id ? { ...row, courseCover: '' } : row)
      this.tick()
    } else this.setData({ ['sessions[' + index + '].courseCover']: '' })
  },
  pickDate(event) { this.setData({ selectedDate: event.currentTarget.dataset.date }); return this.listSessions() },
  pickType(event) { this.setData({ selectedType: event.currentTarget.dataset.type }); return this.listSessions() },
  search(event) { wx.navigateTo({ url: pageUrl('member/courses', { keyword: event.detail.value.trim() }) }) },
  openAssistant() { wx.navigateTo({ url: '/pages/member/assistant/index' }) },
  tick() {
    const now = serverNow()
    const seen = new Set(this.data.sessions.map((row) => row.id))
    const upcoming = []
    for (const row of this.upcoming || []) {
      const remaining = countdown(row.saleTime, now)
      if (seen.has(row.id)) continue
      seen.add(row.id)
      upcoming.push({ ...row, remaining, saleLabel: row.saleTime?.slice(5, 16),
        startLabel: row.startTime?.slice(5, 16) })
    }
    this.setData({ upcoming })
  },
  openPage,
})
