const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { countdown, shanghaiTime, timestamp } = require('../../../services/transaction-time')
const { load, pageUrl, openPage } = require('../../../services/transaction-page')

const reasons = { SOLD_OUT: '已约满', ENDED: '已结束', CANCELLED: '已取消', FROZEN: '账户暂时无法约课' }

Page({
  data: { detail: null, availability: null, courseCover: '', priceLabel: '', loading: false, error: '', stockError: '', remaining: '', canContinue: false },
  onLoad({ id }) {
    this.path = '/schedule/' + encodeURIComponent(id)
    this.scheduleId = id
  },
  onShow() {
    if (!requireRole(0)) return
    this.active = true
    this.setData({ canJoin: false, waitlist: null, waitlistError: '' })
    this.timer = setInterval(() => this.tick(), 1000)
    this.stockTimer = setInterval(() => this.refreshStock(), 10000)
    return this.refresh()
  },
  onHide() {
    this.active = false
    clearInterval(this.timer)
    clearInterval(this.stockTimer)
  },
  onUnload() { this.onHide() },
  refresh() {
    return load(this, async () => {
      const detail = await request({ path: this.path })
      const date = detail.startTime.slice(0, 10)
      const dateLabel = date === shanghaiTime(serverNow()).slice(0, 10) ? '今天' : date.slice(5)
      this.setData({
        detail, courseCover: '', priceLabel: Number(detail.price).toFixed(2),
        timeLabel: dateLabel + ' ' + detail.startTime.slice(11, 16) + ' – ' + detail.endTime.slice(11, 16),
        reviewText: '',
      })
      if (detail.courseId) {
        this.loadCourseCover(detail)
        this.loadReview(detail.courseId)
      }
      this.tick()
      await this.refreshStock()
      if (this.data.canJoin) await this.refreshWaitlist()
    })
  },
  async loadCourseCover(detail) {
    const coverQuery = {}
    this.coverQuery = coverQuery
    try {
      const course = await request({ path: '/course/' + encodeURIComponent(detail.courseId), auth: false })
      if (this.active && this.coverQuery === coverQuery && this.data.detail.courseId === detail.courseId) {
        this.setData({ courseCover: course.coverUrl?.trim() || '' })
      }
    } catch (_) {
      // 封面查询失败时保留可读的详情和预约操作。
    }
  },
  photoFailed(event) {
    if (event.currentTarget.dataset.source === this.data.courseCover) this.setData({ courseCover: '' })
  },
  async loadReview(courseId) {
    try {
      const { records } = await request({ path: '/review/list', query: { courseId, pageSize: 1 } })
      if (this.active && this.data.detail?.courseId === courseId) this.setData({ reviewText: records[0]?.content || '' })
    } catch (_) { /* 评价入口仍可独立访问。 */ }
  },
  async refreshStock() {
    if (!this.active || !this.data.detail || this.stockLoading) return
    this.stockLoading = true
    try {
      const availability = await request({ path: this.path + '/availability' })
      this.setData({ availability, stockError: '' })
    } catch (error) {
      const availability = error.code === 1207 ? { reason: 'ENDED', remain: this.data.detail.remain } : null
      this.setData({ availability, stockError: error.message })
    } finally {
      this.stockLoading = false
      this.tick()
    }
  },
  tick() {
    const { detail, availability } = this.data
    if (!detail) return
    const now = serverNow()
    const remaining = countdown((availability && availability.saleTime) || detail.saleTime, now)
    const statusReason = { 2: 'SOLD_OUT', 3: 'ENDED', 4: 'CANCELLED' }[detail.status]
    const reason = availability ? availability.reason : statusReason
    this.setData({
      remaining,
      canJoin: reason === 'SOLD_OUT' && now < timestamp(detail.startTime) && !remaining,
      blockedReason: reasons[reason] || (now >= timestamp(detail.startTime) ? '场次已开课' : ''),
      canContinue: !remaining && (!reason || reason === 'NOT_ONSALE') && now < timestamp(detail.startTime),
    })
  },
  async refreshWaitlist() {
    try {
      const row = await request({ path: '/waitlist/position/' + encodeURIComponent(this.scheduleId) })
      this.setData({ waitlist: [0, 1].includes(row.status) ? row : null })
    } catch (error) {
      if (error.code !== 1302) this.setData({ waitlistError: error.message })
    }
  },
  async joinWaitlist() {
    if (!this.data.canJoin || this.data.joining || this.data.waitlist) return
    this.setData({ joining: true, waitlistError: '' })
    try {
      const row = await request({ path: '/waitlist', method: 'POST', data: { scheduleId: this.scheduleId } })
      this.setData({ waitlist: row })
      this.openWaitlist()
    } catch (error) {
      if (error.code === 1301) {
        await this.refreshWaitlist()
        this.openWaitlist()
      } else {
        this.setData({ waitlistError: error.message })
        if (error.code === 1207) await this.refreshStock()
      }
    } finally {
      this.setData({ joining: false })
    }
  },
  openWaitlist() {
    const row = this.data.waitlist
    wx.navigateTo({ url: pageUrl('member/waitlist', { id: row && row.waitlistId }) })
  },
  openPage,
  book() {
    if (!this.data.canContinue) return
    wx.navigateTo({ url: pageUrl('member/checkout', { scheduleId: this.scheduleId }) })
  },
})
