const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { countdown, shanghaiTime } = require('../../../services/transaction-time')
const { load, openPage, pageUrl } = require('../../../services/transaction-page')
const { unreadCount } = require('../../../services/notifications')

const types = ['全部', '瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他']
const day = 86400000
function week(now) {
  const today = new Date(now + 8 * 3600000).getUTCDay()
  return Array.from({ length: 7 }, (_, index) => {
    const date = shanghaiTime(now + (index - (today + 6) % 7) * day).slice(0, 10)
    return { date, weekday: '一二三四五六日'[index], day: date.slice(-2) }
  })
}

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
  data: { authorized: false, topInset: 40, nickname: '', upcoming: [], sessions: [], dates: [], types, selectedDate: "", selectedType: 0, scheduleError: "", loading: false, error: '' },
  onLoad() {
    const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync?.()
    this.setData({ topInset: Math.max(40, info?.statusBarHeight || 0) })
  },
  onShow() {
    const session = requireRole(0)
    this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '' })
    if (!session) return
    unreadCount().catch(() => {})
    this.timer = setInterval(() => this.tick(), 1000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer) },
  onUnload() { this.onHide() },
  refresh() {
    return load(this, async () => {
      this.courseCovers = null
      const { list } = await request({ path: '/schedule/onsale', query: { limit: 10 } })
      this.upcoming = list
      const now = serverNow()
      const dates = week(now)
      if (!this.data.selectedDate) this.setData({ dates, selectedDate: shanghaiTime(now).slice(0, 10) })
      await this.listSessions()
      this.tick()
    })
  },
  async listSessions() {
    const { selectedDate: date, selectedType: type } = this.data
    const token = {}
    this.sessionQuery = token
    this.setData({ scheduleError: '', sessions: [] })
    try {
      const { records: venues } = await request({ path: '/venue/list', query: { page: 1, pageSize: 100 } })
      const lists = await Promise.all(venues.map(({ id: venueId }) =>
        request({ path: '/schedule/list', query: { venueId, date, type: type || undefined, pageSize: 100 } })))
      if (this.sessionQuery !== token) return
      const today = shanghaiTime(serverNow()).slice(0, 10)
      const closed = (row) => Number([3, 4].includes(row.status))
      const sessions = lists.flatMap((result) => result.records)
        .sort((a, b) => (date === today ? closed(a) - closed(b) : 0) || a.startTime.localeCompare(b.startTime))
        .map((row) => ({ ...row, displayTime: row.startTime.slice(11, 16),
          priceLabel: Number(row.price).toFixed(2),
          stockLabel: [0, 3, 4].includes(row.status) ? ['未开售', '', '', '已结束', '已取消'][row.status] :
            row.remain > 0 ? '余 ' + row.remain + ' 位' : '已满' }))
      this.setData({ sessions })
      if (sessions.length) await this.applyCourseCovers(sessions, token)
    } catch (error) {
      if (this.sessionQuery === token) this.setData({ scheduleError: error.message })
    }
  },
  async applyCourseCovers(sessions, token) {
    if (!this.courseCovers) {
      const pending = loadCourseCovers().catch(() => {
        if (this.courseCovers === pending) this.courseCovers = null
        return new Map()
      })
      this.courseCovers = pending
    }
    const covers = await this.courseCovers
    if (this.sessionQuery === token) {
      this.setData({ sessions: sessions.map((row) => ({ ...row, courseCover: covers.get(row.courseId) || '' })) })
    }
  },
  photoFailed(event) {
    const { id, source } = event.currentTarget.dataset
    const index = this.data.sessions.findIndex((row) => row.id === id && row.courseCover === source)
    if (index !== -1) this.setData({ ["sessions[" + index + "].courseCover"]: '' })
  },
  pickDate(event) { this.setData({ selectedDate: event.currentTarget.dataset.date }); return this.listSessions() },
  pickType(event) { this.setData({ selectedType: event.currentTarget.dataset.type }); return this.listSessions() },
  search(event) { wx.navigateTo({ url: pageUrl('member/courses', { keyword: event.detail.value.trim() }) }) },
  openAssistant() { wx.navigateTo({ url: '/pages/member/assistant/index' }) },
  tick() {
    const now = serverNow()
    this.setData({ upcoming: (this.upcoming || []).map((row) => ({ ...row, remaining: countdown(row.saleTime, now) })) })
  },
  openPage,
})
